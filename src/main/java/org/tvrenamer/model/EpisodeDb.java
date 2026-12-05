package org.tvrenamer.model;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.tvrenamer.controller.AddEpisodeListener;
import org.tvrenamer.controller.util.FileUtilities;

public class EpisodeDb implements java.beans.PropertyChangeListener {

    private static final Logger logger = Logger.getLogger(
        EpisodeDb.class.getName()
    );
    private static final UserPreferences prefs = UserPreferences.getInstance();

    // Written by the file-adding worker and read/updated by the UI thread
    // (row removal, currentLocationOf), hence a concurrent map.
    private final Map<String, FileEpisode> episodes = new ConcurrentHashMap<>(
        1000
    );

    // Walking folders and parsing filenames can take a long time (a NAS
    // folder of thousands of files), so it runs here rather than on the UI
    // thread (Review R5 #26). One thread: adds run in the order they were
    // requested, and the "already in table" check never races another add.
    // Daemon, so it never keeps the application alive.
    private final ExecutorService addExecutor =
        Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "tvrenamer-add-files");
            t.setDaemon(true);
            return t;
        });

    /** Publish a batch to the listeners after this many files... */
    static final int PUBLISH_BATCH_SIZE = 100;
    /** ...or after this long, whichever comes first. */
    private static final long PUBLISH_INTERVAL_NANOS =
        TimeUnit.MILLISECONDS.toNanos(250);

    public EpisodeDb() {
        prefs.addPropertyChangeListener(this);
    }

    private String ignorableReason(String pathname) {
        // Read live: the list is an immutable snapshot, safe on any thread.
        return ignorableReason(pathname, prefs.getIgnoreKeywords());
    }

    /**
     * Find the first ignore keyword that applies to the file. A keyword
     * applies if the file's own name contains it, or if the folder directly
     * holding the file is named exactly that keyword (so a clip in
     * {@code Release\Sample\} is ignored even when it is named like the real
     * episode). A folder name that merely contains a keyword does not count,
     * so a show folder such as "Proof of Courage" never hides its episodes.
     *
     * @param pathname the file's path
     * @param keywords the ignore keywords (matched case-insensitively)
     * @return the matching keyword, or null if the file is not ignored
     */
    static String ignorableReason(String pathname, List<String> keywords) {
        Path path = Paths.get(pathname);
        Path name = path.getFileName();
        if (name == null) {
            return null;
        }
        String fileNameLower = name.toString().toLowerCase(java.util.Locale.ROOT);
        Path parent = path.getParent();
        Path parentName = (parent == null) ? null : parent.getFileName();
        String parentLower = (parentName == null)
            ? null
            : parentName.toString().trim().toLowerCase(java.util.Locale.ROOT);
        for (String ignoreKeyword : keywords) {
            String keywordLower = ignoreKeyword.toLowerCase(java.util.Locale.ROOT);
            if (fileNameLower.contains(keywordLower)
                    || keywordLower.equals(parentLower)) {
                return ignoreKeyword;
            }
        }
        return null;
    }

    private FileEpisode add(final String pathname) {
        Path path = Paths.get(pathname);
        final FileEpisode episode = new FileEpisode(path);
        episode.setIgnoreReason(ignorableReason(pathname));
        if (!episode.wasParsed()) {
            // Note: unparsed files are still inserted so users can see what failed
            // (the row shows the parse-failure reason; see docs/Completed.md #26).
            logger.warning("Couldn't parse file: " + pathname);
        }
        episodes.put(pathname, episode);
        return episode;
    }

    /**
     * Remove the given key from the Episode database
     *
     * This is called when the user removes a row from the table. It's possible
     * (even if unlikely) that the user might delete the entry, only to re-add
     * it later. And this works fine. But it does cause us to recreate the
     * FileEpisode from scratch. It might be nice to put removed episodes
     * "aside" somewhere that we could still find them, but just know they're
     * not actively in the table.
     *
     * @param key
     *            the key to remove from the Episode database
     */
    public void remove(String key) {
        episodes.remove(key);
    }

    public FileEpisode get(String key) {
        return episodes.get(key);
    }

    private boolean fileIsVisible(Path path) {
        boolean isVisible = false;
        try {
            if (Files.exists(path)) {
                if (Files.isHidden(path)) {
                    logger.finer("ignoring hidden file " + path);
                } else {
                    isVisible = true;
                }
            }
        } catch (IOException | SecurityException e) {
            logger.finer("could not access file; treating as hidden: " + path);
        }
        return isVisible;
    }

    /**
     * Get the current location -- and, therefore, the database key -- for the
     * file that has been referred to by the given key.
     *
     * That is, we know where the file USED TO be. It may still be there; it may
     * have moved. Tell the caller where it is now, which is also how to retrieve
     * its FileEpisode object.
     *
     * @param key
     *            a String, representing a path to the last known location of the
     *            file,
     *            to look up and check
     * @return the current location, if the file still exists; null if the file
     *         is no longer valid
     *
     *         The method might change the internal database, if it detects the file
     *         has
     *         been moved. That means, the key given will no longer be valid when
     *         the
     *         method returns. The return value does not explicitly give an
     *         indication
     *         of whether or not that's true. Callers must simply use the returned
     *         value
     *         as the key after this function returns, or must do a comparison with
     *         the
     *         previous key to see if it's still valid.
     *
     */
    public String currentLocationOf(final String key) {
        if (key == null) {
            return null;
        }

        // Always work with canonical keys so we keep the EpisodeDb mapping stable.
        String canonicalKey = canonicalizeKey(Paths.get(key));

        FileEpisode ep = episodes.get(canonicalKey);
        if (ep == null) {
            // Backward compatibility: older entries may have been stored under a non-canonical key.
            ep = episodes.get(key);
            if (ep != null) {
                episodes.remove(key);
                episodes.put(canonicalKey, ep);
            } else {
                return null;
            }
        }

        Path currentLocation = ep.getPath();
        if (
            fileIsVisible(currentLocation) &&
            Files.isRegularFile(currentLocation)
        ) {
            // OK, the file is good! But that could be true even if
            // it were moved. Now try to see if it's been moved, or if
            // it's still where we think it is.
            String canonicalDirect = canonicalizeKey(currentLocation);

            // If the canonical keys match, we're done.
            if (canonicalKey.equals(canonicalDirect)) {
                return canonicalKey;
            }

            // If both paths refer to the same file, normalize the key so the map stays consistent.
            // (We avoid toRealPath-based canonicalization; see canonicalizeKey(...) for rationale.)
            Path keyPath = Paths.get(canonicalKey);
            if (FileUtilities.isSameFile(currentLocation, keyPath)) {
                // Ensure we are stored under the canonical key.
                if (!episodes.containsKey(canonicalKey)) {
                    episodes.put(canonicalKey, ep);
                }
                return canonicalKey;
            }

            // The file has been moved. Update our database key to the canonical path and return it.
            episodes.remove(canonicalKey);
            episodes.put(canonicalDirect, ep);
            return canonicalDirect;
        } else {
            // The file has disappeared out from under us (or, bizarrely, been replaced
            // by a directory? Anything is possible...). Remove it from the db and let
            // the caller know by returning null.
            episodes.remove(canonicalKey);
            return null;
        }
    }

    private void addFileToQueue(
        final Batch contents,
        final Path path
    ) {
        if (!Files.isRegularFile(path)) {
            logger.fine("skipping non-regular file: " + path);
            return;
        }
        final Path name = path.getFileName();
        if (name == null || !prefs.isExtensionAllowed(name.toString())) {
            logger.fine("skipping file type not in allowed extensions: " + path);
            return;
        }
        final String key = canonicalizeKey(path);
        if (episodes.containsKey(key)) {
            logger.info("already in table: " + key);
        } else {
            FileEpisode ep = add(key);
            contents.add(ep);
        }
    }

    private void addFileIfVisible(
        final Batch contents,
        final Path path
    ) {
        if (fileIsVisible(path) && Files.isRegularFile(path)) {
            addFileToQueue(contents, path);
        }
    }

    private void addFilesRecursively(
        final Batch contents,
        final Path parent,
        final Path filename
    ) {
        if (parent == null) {
            logger.warning("cannot add files; parent is null");
            return;
        }
        if (filename == null) {
            logger.warning("cannot add files; filename is null");
            return;
        }
        final Path fullpath = parent.resolve(filename);
        if (fileIsVisible(fullpath)) {
            if (Files.isDirectory(fullpath)) {
                try (
                    DirectoryStream<Path> files = Files.newDirectoryStream(
                        fullpath
                    )
                ) {
                    if (files != null) {
                        // recursive call
                        files.forEach(pth ->
                            addFilesRecursively(
                                contents,
                                fullpath,
                                pth.getFileName()
                            )
                        );
                    }
                } catch (IOException ioe) {
                    logger.warning("IO Exception descending " + fullpath);
                }
            } else {
                addFileToQueue(contents, fullpath);
            }
        }
    }

    /**
     * Add the given folder to the queue. This is intended to support the
     * "Add Folder" functionality. This method itself does only sanity
     * checking, and if everything's in order, calls addFilesRecursively()
     * to do the actual work.
     *
     * @param pathname the name of a folder
     */
    public void addFolderToQueue(final String pathname) {
        if (!prefs.isRecursivelyAddFolders()) {
            logger.warning(
                "cannot add folder when preference \"add files recursively\" is off"
            );
            return;
        }

        if (pathname == null) {
            logger.warning("cannot add files; pathname is null");
            return;
        }

        final Path path = Paths.get(pathname);
        submit(contents ->
            addFilesRecursively(contents, path.getParent(), path.getFileName()));
    }

    /**
     * Add the given array of filename Strings, each of which are expected to be
     * found within the directory given by the pathPrefix, to the queue.
     * This is intended to support the "Add Files" functionality.
     *
     * @param pathPrefix the directory where the fileNames are found
     * @param fileNames  an array of Strings presumed to represent filenames
     */
    public void addFilesToQueue(final String pathPrefix, String[] fileNames) {
        if (pathPrefix != null) {
            final Path parent = Paths.get(pathPrefix).getParent();
            final String[] names = fileNames.clone();
            submit(contents -> {
                for (String fileName : names) {
                    addFileIfVisible(contents, parent.resolve(fileName));
                }
            });
        }
    }

    /**
     * Add the given array of filename Strings to the queue. This is intended
     * to support Drag and Drop.
     *
     * @param fileNames an array of Strings presumed to represent filenames
     */
    public void addArrayOfStringsToQueue(final String[] fileNames) {
        final boolean descend = prefs.isRecursivelyAddFolders();
        final String[] names = fileNames.clone();
        submit(contents -> {
            for (final String fileName : names) {
                final Path path = Paths.get(fileName);
                if (descend) {
                    addFilesRecursively(
                        contents,
                        path.getParent(),
                        path.getFileName()
                    );
                } else {
                    addFileIfVisible(contents, path);
                }
            }
        });
    }

    /**
     * Run an add request on the worker thread. Listeners receive the new
     * episodes in batches as they are found, on the worker thread; they must
     * hand UI work to their own thread.
     */
    private void submit(final Consumer<Batch> work) {
        try {
            addExecutor.execute(() -> {
                final Batch contents = new Batch();
                try {
                    work.accept(contents);
                } catch (RuntimeException e) {
                    logger.log(Level.WARNING, "Error while adding files", e);
                } finally {
                    contents.flush();
                }
            });
        } catch (RejectedExecutionException e) {
            logger.log(Level.WARNING, "Could not start adding files", e);
        }
    }

    /**
     * Episodes found by one add request, handed to the listeners every
     * {@link #PUBLISH_BATCH_SIZE} files or every quarter second, so rows
     * appear while a large folder is still being walked. Used only on the
     * worker thread.
     */
    private final class Batch {
        private Queue<FileEpisode> pending = new ConcurrentLinkedQueue<>();
        private int count = 0;
        private long lastPublish = System.nanoTime();

        void add(final FileEpisode episode) {
            pending.add(episode);
            count++;
            if (count >= PUBLISH_BATCH_SIZE
                    || System.nanoTime() - lastPublish >= PUBLISH_INTERVAL_NANOS) {
                flush();
            }
        }

        void flush() {
            if (count > 0) {
                publish(pending);
                pending = new ConcurrentLinkedQueue<>();
                count = 0;
            }
            lastPublish = System.nanoTime();
        }
    }

    /**
     * Canonicalize file keys so the same file is less likely to appear multiple times
     * due to path string differences (relative vs absolute, ".." segments, etc.).
     *
     * We intentionally avoid calling {@code Path#toRealPath()} here because it can
     * be slow or fail on network shares/UNC paths. This is a "string-level"
     * canonicalization only.
     */
    private static String canonicalizeKey(final Path path) {
        if (path == null) {
            return "";
        }
        try {
            return path.toAbsolutePath().normalize().toString();
        } catch (Exception ignored) {
            // Best-effort fallback
            return path.toAbsolutePath().toString();
        }
    }

    @Override
    public void propertyChange(java.beans.PropertyChangeEvent evt) {
        if (
            "preference".equals(evt.getPropertyName()) &&
            (evt.getNewValue() == UserPreference.IGNORE_REGEX)
        ) {
            for (FileEpisode ep : episodes.values()) {
                ep.setIgnoreReason(ignorableReason(ep.getFilepath()));
            }
            listeners.forEach(AddEpisodeListener::refreshDestinations);
        }
    }

    /**
     * Standard object method to represent this EpisodeDb as a string.
     *
     * @return string version of this; just says how many episodes are in the map.
     */
    @Override
    public String toString() {
        return "{EpisodeDb with " + episodes.size() + " files}";
    }

    private final Queue<AddEpisodeListener> listeners =
        new ConcurrentLinkedQueue<>();

    /**
     * Register interest in files and folders that are added to the queue.
     *
     * @param listener
     *                 the AddEpisodeListener that should be called when we have
     *                 finished processing
     *                 a folder or array of files
     */
    public void subscribe(AddEpisodeListener listener) {
        listeners.add(listener);
    }

    /**
     * Pass a batch of newly added episodes to each listener. Called on the
     * file-adding worker thread, possibly several times per add request.
     *
     * @param episodes
     *                 the queue of FileEpisode objects we've created since the last
     *                 time we
     *                 published
     */
    private void publish(Queue<FileEpisode> episodes) {
        for (AddEpisodeListener listener : listeners) {
            listener.addEpisodes(episodes);
        }
    }
}
