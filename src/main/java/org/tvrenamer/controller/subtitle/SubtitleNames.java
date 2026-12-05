package org.tvrenamer.controller.subtitle;

import java.util.Locale;
import org.tvrenamer.controller.util.StringUtils;

/**
 * Filename helpers for subtitle sidecar files ({@code .srt}, {@code .ass},
 * {@code .ssa}, {@code .vtt}).
 *
 * <p>A sidecar often carries a language tag and descriptors between its base
 * name and extension ({@code Solar.Drift.2019.en.srt},
 * {@code Solar Drift (2019).pt-BR.forced.srt}). Classification must ignore
 * that tag, and a rename must keep it, so that the renamed sidecar still pairs
 * with its renamed video and is merged in the right language. The tokens
 * recognised here are the ones {@link SubtitlePairing} reads.
 *
 * <p>Pure string logic with no I/O.
 */
public final class SubtitleNames {

    // At most this many trailing tokens are read as a tag ("en.sdh.forced").
    private static final int MAX_TAG_TOKENS = 3;

    private SubtitleNames() {
        // utility class
    }

    /**
     * @param fileName a bare filename (no directory)
     * @return true if the extension is a supported subtitle extension
     */
    public static boolean isSubtitle(final String fileName) {
        return fileName != null
            && SubtitlePairing.SUPPORTED_EXTENSIONS.contains(StringUtils.lowerCaseExtension(fileName));
    }

    /**
     * The language tag and descriptors of a subtitle filename, exactly as
     * written, with the leading dot: ".en" for {@code Solar.Drift.2019.en.srt},
     * ".pt-BR.forced" for {@code Solar Drift (2019).pt-BR.forced.srt}.
     *
     * <p>Only trailing dot-separated tokens that are a known language tag or
     * descriptor count, at most three, and at least one other token must remain
     * before them.
     *
     * @param fileName a bare filename (no directory)
     * @return the tag with its leading dot, or "" if the file is not a subtitle
     *     or has no tag
     */
    public static String languageTag(final String fileName) {
        if (!isSubtitle(fileName)) {
            return "";
        }
        String base = StringUtils.stripExtension(fileName);
        String[] parts = base.split("\\.", -1);
        int first = parts.length;
        while (first > 1 && parts.length - first < MAX_TAG_TOKENS && isTagToken(parts[first - 1])) {
            first--;
        }
        if (first == parts.length) {
            return "";
        }
        StringBuilder tag = new StringBuilder();
        for (int i = first; i < parts.length; i++) {
            tag.append('.').append(parts[i]);
        }
        return tag.toString();
    }

    /**
     * @param fileName a bare filename (no directory)
     * @return the filename with its subtitle language tag removed
     *     ({@code Solar.Drift.2019.en.srt} becomes {@code Solar.Drift.2019.srt});
     *     other names are returned unchanged
     */
    public static String withoutLanguageTag(final String fileName) {
        String tag = languageTag(fileName);
        if (tag.isEmpty()) {
            return fileName;
        }
        String base = StringUtils.stripExtension(fileName);
        String ext = fileName.substring(base.length());
        return base.substring(0, base.length() - tag.length()) + ext;
    }

    private static boolean isTagToken(final String raw) {
        if (raw == null || raw.isEmpty()) {
            return false;
        }
        String token = raw.toLowerCase(Locale.ROOT);
        return Descriptor.fromToken(token).isPresent()
            || SubtitleLanguages.normalizeFilenameTag(token).isPresent();
    }
}
