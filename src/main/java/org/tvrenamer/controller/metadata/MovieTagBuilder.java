package org.tvrenamer.controller.metadata;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.tvrenamer.controller.util.StringUtils;
import org.tvrenamer.model.Movie;

/**
 * Builds the tag payloads and command lines for movie tagging. Pure logic,
 * no process execution, so it is unit-testable.
 *
 * <p>The tag set mirrors what common movie taggers write, so media players
 * show the same fields (see docs/Movies Spec.md).
 */
final class MovieTagBuilder {

    private static final Logger LOGGER = Logger.getLogger(MovieTagBuilder.class.getName());

    /** Name the cover attachment gets inside MKV files. */
    static final String MKV_COVER_NAME = "cover.jpg";

    private MovieTagBuilder() {}

    /** Matroska global tags XML (target 50 = movie). */
    static String mkvTagsXml(Movie m) {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<Tags>\n");
        xml.append("  <Tag>\n");
        xml.append("    <Targets>\n");
        xml.append("      <TargetTypeValue>50</TargetTypeValue>\n");
        xml.append("      <TargetType>MOVIE</TargetType>\n");
        xml.append("    </Targets>\n");
        String cast = String.join(", ", m.cast());
        simple(xml, "TITLE", m.displayName());
        simple(xml, "ARTIST", cast);
        simple(xml, "ACTOR", cast);
        simple(xml, "DIRECTOR", String.join(", ", m.directors()));
        simple(xml, "PRODUCER", String.join(", ", m.producers()));
        simple(xml, "PRODUCTION_STUDIO", m.studio());
        simple(xml, "GENRE", String.join(", ", m.genres()));
        simple(xml, "DATE_RELEASED", m.releaseDate());
        simple(xml, "DATE_RELEASE", m.releaseDate());
        simple(xml, "DATE_RECORDED", m.releaseDate());
        simple(xml, "CONTENT_TYPE", "Movie");
        simple(xml, "DESCRIPTION", m.tagline());
        simple(xml, "SUMMARY", m.tagline());
        simple(xml, "SYNOPSIS", m.overview());
        simple(xml, "LAW_RATING", m.certification());
        simple(xml, "RATING", m.certification());
        simple(xml, "IMDB", m.imdbId());
        simple(xml, "TMDB", "movie/" + m.tmdbId());
        xml.append("  </Tag>\n");
        xml.append("</Tags>\n");
        return xml.toString();
    }

    private static void simple(StringBuilder xml, String name, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        xml.append("    <Simple>\n");
        xml.append("      <Name>").append(name).append("</Name>\n");
        xml.append("      <String>").append(StringUtils.escapeXml(value)).append("</String>\n");
        xml.append("    </Simple>\n");
    }

    /**
     * Matroska cover-art attachment names (cover, small_cover, cover_land,
     * small_cover_land) with any image extension, e.g. a cover.png left by
     * another tool.
     */
    private static final Pattern COVER_NAME =
        Pattern.compile("(?i)(small_)?cover(_land)?\\.[a-z0-9]+");

    /**
     * Names of the cover-art attachments listed in {@code mkvmerge -J}
     * output, without duplicates.
     *
     * @return the names, or null when the output cannot be parsed (the caller
     *         then falls back to deleting cover.jpg only)
     */
    static List<String> coverAttachmentNames(String identifyJson) {
        if (identifyJson == null || identifyJson.isBlank()) {
            return null;
        }
        try {
            JsonObject root = JsonParser.parseString(identifyJson).getAsJsonObject();
            Set<String> names = new LinkedHashSet<>();
            JsonElement attachments = root.get("attachments");
            if (attachments != null && attachments.isJsonArray()) {
                for (JsonElement a : attachments.getAsJsonArray()) {
                    JsonElement name = a.isJsonObject() ? a.getAsJsonObject().get("file_name") : null;
                    if (name != null && name.isJsonPrimitive()
                            && COVER_NAME.matcher(name.getAsString()).matches()) {
                        names.add(name.getAsString());
                    }
                }
            }
            return new ArrayList<>(names);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Same as the six-argument form, deleting only an existing cover.jpg. */
    static List<String> mkvpropeditCommand(String tool, Path video, Path tagsXml,
                                           String segmentTitle, Path cover) {
        return mkvpropeditCommand(tool, video, tagsXml, segmentTitle, cover, null);
    }

    /**
     * mkvpropedit command: replace global tags, set the segment title, and
     * (when a cover is given) delete the existing cover attachments and add
     * the new cover.jpg.
     *
     * <p>Attachment options must precede {@code --add-attachment}. Deleting a
     * cover that does not exist is only a warning (exit code 1).
     *
     * @param oldCovers attachment names to delete; null when unknown, which
     *                  deletes cover.jpg only
     */
    static List<String> mkvpropeditCommand(String tool, Path video, Path tagsXml,
                                           String segmentTitle, Path cover,
                                           List<String> oldCovers) {
        List<String> cmd = new ArrayList<>();
        cmd.add(tool);
        cmd.add(video.toString());
        cmd.add("--tags");
        cmd.add("global:" + tagsXml);
        cmd.add("--edit");
        cmd.add("info");
        cmd.add("--set");
        cmd.add("title=" + segmentTitle);
        if (cover != null) {
            for (String old : oldCovers == null ? List.of(MKV_COVER_NAME) : oldCovers) {
                cmd.add("--delete-attachment");
                cmd.add("name:" + old);
            }
            cmd.add("--attachment-name");
            cmd.add(MKV_COVER_NAME);
            cmd.add("--attachment-mime-type");
            cmd.add("image/jpeg");
            cmd.add("--add-attachment");
            cmd.add(cover.toString());
        }
        return cmd;
    }

    /** AtomicParsley command writing iTunes movie atoms and, optionally, artwork. */
    static List<String> atomicParsleyCommand(String tool, Path video, Movie m, Path cover) {
        return atomicParsleyCommand(
            tool, video, m, cover,
            org.tvrenamer.model.UserPreferences.getInstance().getMovieCertificationCountry());
    }

    /**
     * @param ratingCountry the country the movie's certification belongs to;
     *     AtomicParsley's --contentRating expects US (MPAA/TV) values, so
     *     the argument is skipped for any other country
     */
    static List<String> atomicParsleyCommand(
        String tool, Path video, Movie m, Path cover, String ratingCountry
    ) {
        List<String> cmd = new ArrayList<>();
        cmd.add(tool);
        cmd.add(video.toString());
        cmd.add("--overWrite");
        add(cmd, "--title", m.displayName());
        add(cmd, "--artist", String.join(", ", m.cast()));
        add(cmd, "--genre", String.join(", ", m.genres()));
        add(cmd, "--year", m.releaseDate());
        add(cmd, "--description", m.tagline());
        add(cmd, "--longdesc", m.overview());
        cmd.add("--stik");
        cmd.add("Movie");
        if ("US".equalsIgnoreCase(ratingCountry)) {
            add(cmd, "--contentRating", m.certification());
        } else {
            LOGGER.log(Level.FINE, () -> "not writing contentRating: rating country "
                + ratingCountry + " is not US");
        }
        if (m.imdbId() != null && m.imdbId().matches("tt\\d+")) {
            // Freeform iTunes atom ----:com.apple.iTunes:IMDB, the usual home
            // for an IMDb id in MP4 files.
            cmd.add("--rDNSatom");
            cmd.add(m.imdbId());
            cmd.add("name=IMDB");
            cmd.add("domain=com.apple.iTunes");
        }
        if (cover != null) {
            cmd.add("--artwork");
            cmd.add("REMOVE_ALL");
            cmd.add("--artwork");
            cmd.add(cover.toString());
        }
        return cmd;
    }

    /** ffmpeg remux-and-tag command (text tags only; no artwork). */
    static List<String> ffmpegCommand(String tool, Path video, Path tempOut, Movie m) {
        List<String> cmd = new ArrayList<>();
        cmd.add(tool);
        cmd.add("-y");
        cmd.add("-i");
        cmd.add(video.toString());
        cmd.add("-map");
        cmd.add("0");
        cmd.add("-c");
        cmd.add("copy");
        meta(cmd, "title", m.displayName());
        meta(cmd, "artist", String.join(", ", m.cast()));
        meta(cmd, "genre", String.join(", ", m.genres()));
        meta(cmd, "date", m.releaseDate());
        meta(cmd, "description", m.tagline());
        meta(cmd, "synopsis", m.overview());
        meta(cmd, "media_type", "9");
        cmd.add(tempOut.toString());
        return cmd;
    }

    private static void add(List<String> cmd, String flag, String value) {
        if (value != null && !value.isBlank()) {
            cmd.add(flag);
            cmd.add(value);
        }
    }

    private static void meta(List<String> cmd, String key, String value) {
        if (value != null && !value.isBlank()) {
            cmd.add("-metadata");
            cmd.add(key + "=" + value);
        }
    }
}
