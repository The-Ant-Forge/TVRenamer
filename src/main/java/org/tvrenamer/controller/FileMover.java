package org.tvrenamer.controller;

import static org.tvrenamer.controller.util.FileUtilities.safePath;
import static org.tvrenamer.model.util.Constants.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.tvrenamer.controller.metadata.MetadataTaggingController;
import org.tvrenamer.controller.subtitle.SubtitleNames;
import org.tvrenamer.controller.util.FileUtilities;
import org.tvrenamer.controller.util.StringUtils;
import org.tvrenamer.model.FileEpisode;
import org.tvrenamer.model.MoveObserver;
import org.tvrenamer.model.UserPreferences;

public class FileMover implements Callable<Boolean> {

    // True if this mover is expected to use copy+delete (cross-filesystem move) rather than rename.
    // Used by UI to include only copy operations in overall progress.
    private volatile boolean willUseCopyAndDelete = false;

    static final Logger logger = Logger.getLogger(FileMover.class.getName());
    static final UserPreferences userPrefs = UserPreferences.getInstance();

    private final FileEpisode episode;
    private org.tvrenamer.model.WorkPlan workPlan = null;
    private boolean tagWasAttempted = false;

    static final String TAG_NOTE_DISABLED =
        "Not tagged: tagging is off (Preferences > General)";
    static final String TAG_NOTE_FAILED =
        "Tagging failed (run with debug logging for details)";
    /**
     * Set when the source-side subtitle merge has consumed this file (deleting
     * its source .srt because delete-after-merge is enabled).  When true, this
     * FileMover's {@link #call} short-circuits — no move, no tag — but still
     * ticks the WorkPlan so the predicted unit is accounted for.
     */
    private volatile boolean consumedByMerge = false;
    private final Path destRoot;
    private final String destBasename;
    private final String destSuffix;
    private MoveObserver observer = null;
    Integer destIndex = null;

    // Duplicate video files found after the move (if cleanup preference is enabled).
    private final List<Path> foundDuplicates = new ArrayList<>();

    // When true, skip the writability probe in call() because MoveRunner already verified this directory.
    private boolean directoryPreVerified = false;

    /**
     * Constructs a FileMover to move the given episode.
     *
     * @param episode
     *    the FileEpisode we intend to move
     */
    public FileMover(FileEpisode episode) {
        this.episode = episode;

        destRoot = episode.getMoveToPath();
        destBasename = episode.getDestinationBasename();
        destSuffix = episode.getFilenameSuffix();
    }

    /**
     * Sets the progress observer for this FileMover
     *
     * @param observer
     *   the observer to add
     */
    public void addObserver(MoveObserver observer) {
        this.observer = observer;
    }

    /**
     * Marks this FileMover's destination directory as already verified writable.
     * When set, call() will skip the writability probe for efficiency.
     *
     * @param verified true if the directory has been pre-verified by the caller
     */
    public void setDirectoryPreVerified(boolean verified) {
        this.directoryPreVerified = verified;
    }

    /**
     * Provide a {@link org.tvrenamer.model.WorkPlan} so this FileMover can
     * tick progress as discrete operations complete.  Two ticks are issued
     * per successful run: one for the rename/move, and (only if tagging
     * actually fired) one for the metadata tag op.  When no plan is set,
     * {@code maybeTick} is a no-op.
     */
    public void setWorkPlan(org.tvrenamer.model.WorkPlan plan) {
        this.workPlan = plan;
    }

    /**
     * Mark this FileMover as fully consumed by the source-side subtitle merge.
     * Used when {@code deleteSubtitlesAfterMerge} is enabled — the source .srt
     * has been embedded into its paired media and the original deleted, so
     * there's nothing left for this mover to do.  When set, {@link #call}
     * short-circuits to a successful no-op while still ticking the WorkPlan so
     * the budgeted move unit isn't lost.
     */
    public void setConsumedByMerge(boolean consumed) {
        this.consumedByMerge = consumed;
    }

    private void tick() {
        if (workPlan != null) {
            workPlan.tick();
        }
    }

    /**
     * Whether this mover's budgeted MOVE unit has been ticked.  Every mover
     * is predicted as exactly one move unit; call() guarantees the tick fires
     * exactly once on every path — success, failure, or short-circuit —
     * so a failed move can no longer stall the bar below 100%.
     */
    private volatile boolean moveUnitTicked = false;

    private void tickMoveUnitOnce() {
        if (!moveUnitTicked) {
            moveUnitTicked = true;
            tick();
        }
    }

    /**
     * Returns duplicate video files found after this move (if cleanup preference is enabled).
     *
     * @return unmodifiable list of duplicate paths found (empty if none or preference disabled)
     */
    public List<Path> getFoundDuplicates() {
        return Collections.unmodifiableList(foundDuplicates);
    }

    /**
     * Returns the actual destination path if the move was successful, or null otherwise.
     * Used by MoveRunner to filter duplicates that match successfully moved files.
     *
     * @return the destination path if move succeeded, null otherwise
     */
    public Path getActualDestinationIfSuccess() {
        return episode.isSuccess() ? episode.getPath() : null;
    }

    private void setFailureAndLog(
        Path source,
        Path dest,
        String message,
        Throwable t
    ) {
        episode.setFailToMove();
        if (t == null) {
            logger.warning(
                message +
                    "\n  source=" +
                    safePath(source) +
                    "\n  dest=" +
                    safePath(dest)
            );
        } else {
            logger.log(
                Level.WARNING,
                message +
                    "\n  source=" +
                    safePath(source) +
                    "\n  dest=" +
                    safePath(dest),
                t
            );
        }
    }

    /**
     * Gets the current location of the file to be moved
     *
     * @return the Path where the file is currently located
     */
    public Path getCurrentPath() {
        return episode.getPath();
    }

    /**
     * @return true if the file being moved is a movie rather than a TV episode
     */
    public boolean isMovie() {
        return episode.isMovie();
    }

    /**
     * Gets the size (in bytes) of the file to be moved
     *
     * @return the size of the file
     */
    public long getFileSize() {
        return episode.getFileSize();
    }

    /**
     * The filename of the destination we want to move the file to.
     * We may not be able to actually use this filename due to a conflict,
     * in which case, we will probably add an index and use a subdirectory.
     * But this is the name we WANT to change it to.
     *
     * @return the filename that we want to move the file to
     */
    public String getDesiredDestName() {
        return destBasename + destSuffix;
    }

    /**
     * Gets the name of the directory we should move the file to, as a Path.
     *
     * We call it the "moveToDirectory" because "destinationDirectory" is used more
     * to refer to the top-level directory: the one the user specified in the dialog
     * for user preferences.  This is the subdirectory of that folder that the file
     * should actually be placed in.
     *
     * @return the directory we should move the file to, as a Path.
     */
    public Path getMoveToDirectory() {
        return destRoot;
    }

    /**
     * Try to clean up, and log errors, after a move attempt has failed.
     * This is more likely to be useful in the case where the "move" was
     * actually a copy-and-delete, but it's possible a straightforward
     * move also could have partially completed before failing.
     *
     * @param source
     *            The source file we had wanted to move.
     * @param dest
     *            The destination where we tried to move the file.
     * @param destCreatedByUs
     *            true only if any file now at {@code dest} was created by
     *            this attempt.  A file that was already there (the user's
     *            existing copy, in overwrite mode) is never deleted.
     *
     */
    private void failToCopy(
        final Path source,
        final Path dest,
        final boolean destCreatedByUs
    ) {
        // Mark failure early; we may add more detail below.
        episode.setFailToMove();

        // Delete the destination only when it is our own incomplete copy AND
        // the source still exists; otherwise it may be the user's existing
        // file, or the only remaining copy of the source.
        if (dest != null && destCreatedByUs && Files.exists(dest)
            && Files.exists(source)) {
            // An incomplete copy was done. Try to clean it up.
            FileUtilities.deleteFile(dest);
            if (Files.exists(dest)) {
                logger.warning(
                    "made incomplete copy of \"" +
                        source +
                        "\" to \"" +
                        dest +
                        "\" and could not clean it up"
                );
                return;
            }
        }

        logger.warning("failed to move " + source);

        // Best-effort cleanup of newly created empty folders, if the destination file is not present.
        if (dest != null && Files.notExists(dest)) {
            // Movies go flat into their own folder (which may not be under the TV
            // destination), so the cleanup must stop at the movie folder itself.
            Path outDir = episode.isMovie()
                ? userPrefs.getMovieDestinationDirectory()
                : userPrefs.getDestinationDirectory();
            if (outDir != null) {
                Path parent = dest.getParent();
                while (
                    (parent != null) &&
                    !FileUtilities.isSameFile(parent, outDir)
                ) {
                    boolean rmdired = FileUtilities.rmdir(parent);
                    if (rmdired) {
                        logger.info("removing empty directory " + parent);
                    } else {
                        break;
                    }
                    parent = parent.getParent();
                }
            }
        }
    }

    /**
     * Copies the source file to the destination, and deletes the source.
     *
     * <p>If the destination cannot be created or is a read-only file, the
     * method returns <code>false</code>.  Otherwise, the contents of the
     * source are copied to the destination, the source is deleted, and
     * <code>true</code> is returned.
     *
     * @param source
     *            The source file to move.
     * @param dest
     *            The destination where to move the file.
     *
     */
    private void copyAndDelete(final Path source, final Path dest) {
        if (observer != null) {
            observer.initializeProgress(episode.getFileSize());
        }

        // Never delete a destination that is the source under another path
        // (mapped drive vs UNC): the "existing destination" IS the source.
        if (FileUtilities.isSameFile(source, dest)) {
            setFailureAndLog(
                source,
                dest,
                "cannot copy; destination is the source file",
                null
            );
            return;
        }

        // If overwrite is enabled and destination exists, delete it first.
        // Until that delete succeeds, the file at dest is not ours.
        if (userPrefs.isAlwaysOverwriteDestination() && Files.exists(dest)) {
            logger.info("overwriting existing file (copy path): " + dest);
            if (!FileUtilities.deleteFile(dest)) {
                setFailureAndLog(
                    source,
                    dest,
                    "failed to delete existing destination for overwrite",
                    null
                );
                failToCopy(source, dest, false);
                return;
            }
        }

        boolean ok = FileUtilities.copyWithUpdates(source, dest, observer);
        if (ok) {
            ok = FileUtilities.deleteFile(source);
            if (!ok) {
                setFailureAndLog(
                    source,
                    dest,
                    "failed to delete original after copy",
                    null
                );
            }
        }

        if (ok) {
            episode.setCopied();
        } else {
            // Any pre-existing dest was deleted above (or never existed), so
            // whatever is at dest now came from this copy.
            failToCopy(source, dest, true);
        }
    }

    private void finishMove(
        final Path actualDest,
        final FileTime originalMtime
    ) {
        // Move/rename op succeeded — tick the unified progress bar once.
        // Tag op (if it runs below) ticks separately inside tagFileIfEnabled.
        tickMoveUnitOnce();

        try {
            if (userPrefs.isPreserveFileModificationTime()) {
                // Preserve original timestamp (default behavior for the fork).
                if (originalMtime != null) {
                    Files.setLastModifiedTime(actualDest, originalMtime);
                }
            } else {
                // Legacy behavior: set mtime to "now".
                FileTime now = FileTime.fromMillis(System.currentTimeMillis());
                Files.setLastModifiedTime(actualDest, now);
            }
        } catch (IOException ioe) {
            // The file moved successfully; failing to adjust its timestamp is
            // cosmetic.  Marking the episode failed here (previous behaviour)
            // made the row show a failure for a completed move AND excluded
            // the file from post-batch subtitle merge and duplicate filtering
            // (getActualDestinationIfSuccess() returned null).  Common on SMB
            // shares that reject attribute writes — warn and carry on.
            logger.log(
                Level.WARNING,
                "moved " + actualDest + " but could not set modification time",
                ioe
            );
        }

        // Tagging now runs at the source location before the move (see
        // doActualMove); the moved file already carries the tagged metadata
        // by this point.  Nothing tag-related happens here.

        // Optional: find duplicate video files in the destination directory.
        // They'll be shown to the user for confirmation after all moves complete.
        // Only scan when moving video files — moving subtitles/metadata should not
        // trigger the duplicate scan (which would surface the video file itself).
        String destFilename = actualDest.getFileName().toString();
        if (userPrefs.isCleanupDuplicateVideoFiles()
                && FileUtilities.hasVideoExtension(destFilename)) {
            Path destDir = actualDest.getParent();
            if (destDir != null) {
                // Get show name and season/episode for fuzzy matching
                String showName = null;
                var actualShow = episode.getActualShow();
                if (actualShow != null) {
                    showName = StringUtils.makeQueryString(actualShow.getName());
                }
                int[] seasonEp = null;
                var placement = episode.getEpisodePlacement();
                if (placement != null) {
                    seasonEp = new int[] { placement.season(), placement.episode() };
                }
                List<Path> dups = FileUtilities.findDuplicateVideoFiles(
                    actualDest,
                    destDir,
                    showName,
                    seasonEp
                );
                if (!dups.isEmpty()) {
                    foundDuplicates.addAll(dups);
                    logger.info("Found " + dups.size() + " duplicate video file(s) for review");
                }
            }
        }
    }

    /**
     * Tag the video file with TV metadata if the preference is enabled.
     * Failures are logged but do not affect the overall move operation.
     *
     * @param videoFile the file to tag, at its current (pre-move) location
     * @param destPath where the file is about to be moved; its name feeds the title
     *        tags.  Null when the file is already in place and keeps its name.
     */
    private void tagFileIfEnabled(final Path videoFile, final Path destPath) {
        episode.setTagNote(null);
        Path videoName = videoFile.getFileName();
        String extension = (videoName == null) ? "" : StringUtils.getExtension(videoName.toString());
        if (!userPrefs.isTagVideoMetadata()) {
            // Movies are usually tagged on purpose, so say why one was not.
            // TV rows stay quiet: many users leave episode tagging off.
            if (episode.isMovie() && new MetadataTaggingController().supportsExtension(extension)) {
                episode.setTagNote(TAG_NOTE_DISABLED);
            }
            return;
        }
        tagWasAttempted = true;
        try {
            MetadataTaggingController taggingController = new MetadataTaggingController();
            Path destName = (destPath == null) ? null : destPath.getFileName();
            MetadataTaggingController.TaggingResult result = taggingController.tagIfEnabled(
                videoFile, episode, (destName == null) ? null : destName.toString());
            if (!result.isOk()) {
                logger.warning("Failed to tag metadata for: " + videoFile);
            }
            if (result == MetadataTaggingController.TaggingResult.NO_TOOL) {
                episode.setTagNote("Not tagged: "
                    + MetadataTaggingController.missingToolDescription(extension));
            } else if (result == MetadataTaggingController.TaggingResult.FAILED) {
                episode.setTagNote(TAG_NOTE_FAILED);
            }
            // Only tick when a predicted tag unit was consumed.  UNSUPPORTED
            // (e.g. .srt files) and DISABLED produce no tag work and were
            // never budgeted — phantom ticks push the bar past 100%.
            // NO_TOOL ticks: the file has a taggable extension, so its unit
            // WAS predicted; the missing tool consumes it as a no-op (before
            // NO_TOOL existed, this case reported SUCCESS and ticked, so the
            // accounting is unchanged — just correctly labelled now).
            if (result == MetadataTaggingController.TaggingResult.SUCCESS
                    || result == MetadataTaggingController.TaggingResult.FAILED
                    || result == MetadataTaggingController.TaggingResult.NO_TOOL) {
                tick();
            }
        } catch (Exception e) {
            logger.log(Level.WARNING, "Exception during metadata tagging for: " + videoFile, e);
            episode.setTagNote(TAG_NOTE_FAILED);
            // Tag op finished even if it failed — tick so the bar can still reach 100%.
            tick();
        }
    }

    /**
     * Execute the file move action.  This method assumes that all sanity checks have been
     * completed and that everything is ready to go: source file and destination directory
     * exist, destination file doesn't, etc.
     *
     * At the end, if the move was successful, it sets the file modification time.
     * Does not return a value, but sets the episode status.
     *
     * @param srcPath
     *    the Path to the file to be moved
     * @param destPath
     *    the Path to which the file should be moved
     * @param tryRename
     *    if false, do not try to simply rename the file; always do a "copy-and-delete"
     */
    private void doActualMove(
        final Path srcPath,
        final Path destPath,
        final boolean tryRename
    ) {
        logger.log(Level.FINE, () -> "Going to move\n  '" + srcPath + "'\n  '" + destPath + "'");

        // Capture original mtime before moving. Best-effort: if we can't read it, we fall back
        // to leaving the destination mtime unchanged (for preserve mode) or setting "now"
        // (for legacy mode).
        FileTime originalMtime = null;
        try {
            originalMtime = Files.getLastModifiedTime(srcPath);
        } catch (IOException e) {
            logger.log(Level.FINE, () -> "Could not read mtime from " + srcPath + ": " + e.getMessage());
        }

        // Record whether this move will require copy+delete (used for overall progress reporting).
        willUseCopyAndDelete = !tryRename;

        // Local tagging: run BEFORE the move so the tag tool reads/writes
        // on the source disk (typically a fast local volume) rather than
        // over a network share.  After the move, the moved file already
        // carries the embedded metadata.  Title tags use destPath's name,
        // since the file has not been renamed yet.
        if (observer != null && userPrefs.isTagVideoMetadata()) {
            observer.onPhaseChange(org.tvrenamer.model.RowPhase.TAGGING);
        }
        tagFileIfEnabled(srcPath, destPath);

        // Per-row phase signal: file is now being moved/copied.
        if (observer != null) {
            observer.onPhaseChange(org.tvrenamer.model.RowPhase.MOVING);
        }

        if (tryRename) {
            boolean overwrite = userPrefs.isAlwaysOverwriteDestination();
            // A rename that fails leaves a file that was already at destPath
            // untouched; failToCopy must not mistake it for an incomplete copy.
            boolean destExistedBefore = Files.exists(destPath);
            Path actualDest = FileUtilities.renameFile(srcPath, destPath, overwrite);
            if (actualDest == null) {
                setFailureAndLog(
                    srcPath,
                    destPath,
                    "unable to rename/move file",
                    null
                );
                failToCopy(srcPath, destPath, !destExistedBefore);
                return;
            }
            if (destPath.equals(actualDest)) {
                episode.setRenamed();
            } else {
                episode.setPath(actualDest);
                logger.warning(
                    "actual destination did not match intended:\n  " +
                        actualDest +
                        "\n  " +
                        destPath
                );
                episode.setMisnamed();
                return;
            }
        } else {
            logger.info("different disks: " + srcPath + " and " + destPath);
            copyAndDelete(srcPath, destPath);
            if (!episode.isSuccess()) {
                return;
            }
        }

        episode.setPath(destPath);
        finishMove(destPath, originalMtime);
    }

    /**
     * Execute the move using real paths.  Also does side-effects, like
     * updating the FileEpisode.
     *
     * @param realSrc
     *    the "real" Path of the source file to be moved
     * @param destPath
     *    the "real" destination where the file should be moved; can contain
     *    non-existent directories, which will be created
     * @param destDir
     *    an existent ancestor of destPath
     */
    private void tryToMoveRealPaths(Path realSrc, Path destPath, Path destDir) {
        boolean tryRename = FileUtilities.areSameDisk(realSrc, destDir);
        Path srcDir = realSrc.getParent();

        doActualMove(realSrc, destPath, tryRename);
        if (!episode.isSuccess()) {
            logger.info("failed to move " + realSrc);
            return;
        }

        logger.info("successful:\n  " + realSrc + "\n  " + destPath);
        if (userPrefs.isRemoveEmptiedDirectories()) {
            FileUtilities.removeIfEmpty(srcDir);
        }
    }

    /**
     * The destination filename with the version index added.  A subtitle's
     * language tag stays last, after the index ("Name (2).en.srt"), so the
     * sidecar still pairs with the video "Name (2).mkv".
     */
    String versionedFilename() {
        final String desired = destBasename + destSuffix;
        final String tag = SubtitleNames.languageTag(desired);
        if (!tag.isEmpty() && destBasename.endsWith(tag)) {
            return destBasename.substring(0, destBasename.length() - tag.length())
                + versionString() + tag + destSuffix;
        }
        return destBasename + versionString() + destSuffix;
    }

    /**
     * Create the version string for the destination filename.
     *
     * @return destination filename with a version added
     */
    String versionString() {
        if (destIndex == null) {
            return "";
        }
        return " (" + destIndex + ")";
    }

    /**
     * Whether this mover is expected to use copy+delete (cross-filesystem move) rather than rename.
     *
     * @return true if copy+delete is expected; false if a rename/move is expected
     */
    public boolean willUseCopyAndDelete() {
        return willUseCopyAndDelete;
    }

    /**
     * Check/verify numerous things, and if everything is as it should be,
     * execute the move.
     *
     * This sanity-checks the move: the source file must exist, the destination
     * file should not, etc.  It may actually change things, e.g., if the
     * destination directory doesn't exist, it will try to create it.  It also
     * gathers information, like whether the source and destination are on the
     * same file store.  And it does side-effects, like updating the FileEpisode.
     */
    private void tryToMoveFile() {
        Path srcPath = episode.getPath();
        if (Files.notExists(srcPath)) {
            // Explicitly mark the failure so the UI has a diagnosable reason
            // rather than a generic unexplained non-success.  (The episode
            // would read as unsuccessful anyway, but with no cause recorded.)
            setFailureAndLog(
                srcPath,
                null,
                "source file no longer exists",
                null
            );
            return;
        }

        final Path realSrc;
        try {
            realSrc = srcPath.toRealPath();
        } catch (IOException ioe) {
            setFailureAndLog(
                srcPath,
                null,
                "could not get real path of source",
                ioe
            );
            return;
        }

        Path destDir = destRoot;
        String filename = destBasename + destSuffix;
        boolean usingDuplicatesDir = false;
        // A file already at its clean name keeps it, even if it was given an
        // index: "already in place" wins over a version suffix.
        boolean occupiesCleanName = destIndex != null
            && FileUtilities.isSameFile(realSrc, destRoot.resolve(filename));
        if (destIndex != null && !occupiesCleanName) {
            if (userPrefs.isMoveEnabled()) {
                destDir = destRoot.resolve(DUPLICATES_DIRECTORY);
                usingDuplicatesDir = true;
            }
            filename = versionedFilename();
        }

        // Skip writability probe if MoveRunner already verified this directory.
        // Always verify duplicates directories since they may not have been pre-checked.
        if (!directoryPreVerified || usingDuplicatesDir) {
            if (!FileUtilities.ensureWritableDirectory(destDir)) {
                setFailureAndLog(
                    srcPath,
                    destDir,
                    "not attempting to move; destination directory not writable",
                    null
                );
                return;
            }
        }

        // Some UNC/SMB paths can fail real-path resolution even when the location is valid and writable.
        // Prefer real paths when available, but fall back to an absolute/normalized path instead of hard-failing.
        Path resolvedDestDir;
        try {
            resolvedDestDir = destDir.toRealPath();
        } catch (IOException ioe) {
            logger.log(
                Level.INFO,
                "could not get real path of destination directory; continuing with non-real path:\n  destDir=" +
                    safePath(destDir) +
                    "\n  source=" +
                    safePath(srcPath),
                ioe
            );
            resolvedDestDir = destDir.toAbsolutePath().normalize();
        }

        Path destPath = resolvedDestDir.resolve(filename);
        // A case-only rename ("pilot.mkv" -> "Pilot.mkv") finds its own
        // source at the destination on Windows; it is not "already in
        // place", it still needs renaming (FileUtilities.renameFile does it
        // via a temporary name).
        boolean caseOnlyRename = FileUtilities.isCaseOnlyRename(realSrc, destPath)
            && FileUtilities.isSameFile(realSrc, destPath);
        if (!caseOnlyRename && Files.exists(destPath)) {
            // Same file under another path (mapped drive vs UNC, a hard
            // link): never overwrite or delete it, or the source destroys
            // itself.  The string comparison alone missed these.
            boolean sameFile = destPath.equals(realSrc)
                || FileUtilities.isSameFile(realSrc, destPath);
            // Exact, case-sensitive: Path.equals ignores case on Windows.
            boolean sameName = destPath.getFileName().toString()
                .equals(realSrc.getFileName().toString());
            if (sameFile && !sameName) {
                setFailureAndLog(
                    srcPath,
                    destPath,
                    "cannot move; destination is another name for the source file",
                    null
                );
                return;
            }
            if (sameFile) {
                logger.info("nothing to be done to " + srcPath);
                episode.setAlreadyInPlace();
                // Still tag metadata even if file is already correctly named.
                // Subtitle merging is handled post-batch by MoveRunner once all
                // siblings (media + subtitles) have been canonicalised.
                tagFileIfEnabled(realSrc, null); // keeps its name: title from realSrc
                return;
            }
            // If overwrite is enabled, allow the move to proceed; doActualMove will handle replacement.
            // Otherwise, fail because we can't move to an existing destination.
            if (!userPrefs.isAlwaysOverwriteDestination()) {
                setFailureAndLog(
                    srcPath,
                    destPath,
                    "cannot move; destination exists",
                    null
                );
                return;
            }
            logger.info("destination exists but overwrite is enabled: " + destPath);
        }

        tryToMoveRealPaths(realSrc, destPath, resolvedDestDir);
    }

    /**
     * Attempt the move, and update the FileEpisode.
     *
     * Using the attributes set in this instance, execute the move
     * functionality, and update the status of the FileEpisode with
     * the result.
     *
     * @return true on success, false otherwise.
     */
    @Override
    public Boolean call() {
        // Source-side merge has already deleted this file's source (it was
        // embedded into its paired media).  Short-circuit: mark the episode
        // as already-in-place so the row reads as success, tick the WorkPlan
        // once to account for the budgeted move unit, and let the observer
        // finish normally so per-row UI cleanup runs.
        if (consumedByMerge) {
            episode.setAlreadyInPlace();
            tickMoveUnitOnce();
            if (observer != null) {
                observer.finishProgress(episode);
            }
            return Boolean.TRUE;
        }
        try {
            // There are numerous reasons why the move would fail. Instead of calling
            // setFailToMove on the episode in each individual case, make the functionality
            // into a subfunction, and set the episode here for any of the failure cases.
            tryToMoveFile();
        } catch (Exception e) {
            String detail = (e instanceof RuntimeException)
                ? "unexpected runtime exception during file move"
                : "exception caught doing file move";
            setFailureAndLog(getCurrentPath(), destRoot, detail, e);
        } finally {
            // Every mover was budgeted exactly one move unit; failure paths
            // and the already-in-place path previously never ticked it,
            // stalling the bar until completeAll() snapped it at batch end.
            tickMoveUnitOnce();
            if (observer != null) {
                observer.finishProgress(episode);
            }
        }

        return episode.isSuccess();
    }
}
