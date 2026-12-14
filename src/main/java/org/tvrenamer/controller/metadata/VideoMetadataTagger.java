package org.tvrenamer.controller.metadata;

import java.nio.file.Path;

import org.tvrenamer.model.FileEpisode;

/**
 * Interface for tagging video files with TV episode metadata.
 * Implementations exist for different container formats (MP4, MKV, etc.)
 */
public interface VideoMetadataTagger {

    /**
     * Check if this tagger supports the given file extension.
     *
     * @param extension file extension including the dot (e.g., ".mp4")
     * @return true if this tagger can handle the format
     */
    boolean supportsExtension(String extension);

    /**
     * Write TV metadata to the video file.
     *
     * <p>Tagging runs on the source file before it is renamed or moved, so
     * {@code videoFile} still carries its old name.  Any tag derived from the
     * file name (the MKV segment title, the MP4 title) must use
     * {@code finalFileName} instead.
     *
     * @param videoFile the video file to tag, at its current location
     * @param episode the episode data to write
     * @param finalFileName the name the file will have after the move, with
     *        extension; null means the file keeps its current name
     * @return true if tagging succeeded, false otherwise
     */
    boolean tagFile(Path videoFile, FileEpisode episode, String finalFileName);

    /**
     * The title tag value for a file: its final name without the extension.
     *
     * @param videoFile the file at its current location
     * @param finalFileName the name after the move, or null to use the current one
     * @return the base name to write as the title
     */
    static String titleFor(Path videoFile, String finalFileName) {
        String name = (finalFileName != null && !finalFileName.isBlank())
            ? finalFileName
            : String.valueOf(videoFile.getFileName());
        return org.tvrenamer.controller.util.StringUtils.getBaseName(name);
    }

    /**
     * Check if the external tool required by this tagger is available.
     *
     * @return true if the tool is installed and accessible
     */
    boolean isToolAvailable();

    /**
     * Get the name of the external tool used by this tagger, for display in UI.
     *
     * @return tool name (e.g. "AtomicParsley", "mkvpropedit"), or "none" if unavailable
     */
    String getToolName();
}
