package org.tvrenamer.controller.tmdb;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.tvrenamer.model.MovieCandidate;

/**
 * Ranks movie search results against a filename-derived title and year,
 * and decides whether the top result is clear enough to pick automatically.
 *
 * <p>Ranking: title similarity first, then year distance, then provider
 * popularity as a tie-breaker. Pure logic, no I/O.
 */
public final class MovieMatcher {

    /** A candidate with its score. */
    public record Scored(MovieCandidate candidate, double score, boolean exactTitle) {}

    /** Ranked candidates plus the automatic pick, if any. */
    public record Result(List<Scored> ranked, MovieCandidate autoPick) {
        public Result {
            ranked = List.copyOf(ranked);
        }

        public boolean needsChoice() {
            return autoPick == null && !ranked.isEmpty();
        }
    }

    private MovieMatcher() {}

    public static Result rank(String title, Integer year, List<MovieCandidate> candidates) {
        String want = normalize(title);
        List<Scored> scored = new ArrayList<>();
        for (MovieCandidate c : candidates) {
            double sim = Math.max(
                similarity(want, normalize(c.title())),
                similarity(want, normalize(c.originalTitle()))
            );
            double score = sim + yearBonus(year, c.year()) +
                Math.min(Math.max(c.popularity(), 0.0), 100.0) / 1000.0;
            scored.add(new Scored(c, score, sim >= 1.0));
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed());
        return new Result(scored, autoPick(year, scored));
    }

    /**
     * The top result is picked automatically when its title matches exactly,
     * its year is within one of the filename year (or the filename has no
     * year), and no other exact-title result is equally close on year.
     */
    private static MovieCandidate autoPick(Integer year, List<Scored> scored) {
        if (scored.isEmpty()) {
            return null;
        }
        Scored top = scored.get(0);
        if (!top.exactTitle()) {
            return null;
        }
        int topDist = yearDistance(year, top.candidate().year());
        if (year != null && topDist > 1) {
            return null;
        }
        for (int i = 1; i < scored.size(); i++) {
            Scored other = scored.get(i);
            // Another exact title no further away on year (e.g. a remake when
            // the filename has no year) means the user must choose.
            if (other.exactTitle() &&
                yearDistance(year, other.candidate().year()) <= topDist) {
                return null;
            }
        }
        return top.candidate();
    }

    private static int yearDistance(Integer want, Integer got) {
        if (want == null || got == null) {
            return Integer.MAX_VALUE / 2;
        }
        return Math.abs(want - got);
    }

    private static double yearBonus(Integer want, Integer got) {
        if (want == null) {
            return 0.0;
        }
        if (got == null) {
            return -0.1;
        }
        int d = Math.abs(want - got);
        if (d == 0) {
            return 0.3;
        }
        if (d == 1) {
            return 0.15;
        }
        return -0.3;
    }

    /**
     * Lower-case, strip accents and punctuation (letters and digits of any
     * script are kept), collapse whitespace, map
     * "&" to "and" and drop a leading article.
     */
    static String normalize(String s) {
        if (s == null) {
            return "";
        }
        String n = Normalizer.normalize(s, Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "")
            .toLowerCase(Locale.ROOT)
            .replace("&", " and ")
            .replaceAll("[^\\p{L}\\p{N}]+", " ")
            .trim();
        n = n.replaceFirst("^(the|a|an) ", "");
        return n;
    }

    /** 1.0 for identical strings, else token Jaccard similarity scaled below 1. */
    static double similarity(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        if (a.equals(b)) {
            return 1.0;
        }
        Set<String> ta = new HashSet<>(Arrays.asList(a.split(" ")));
        Set<String> tb = new HashSet<>(Arrays.asList(b.split(" ")));
        Set<String> inter = new HashSet<>(ta);
        inter.retainAll(tb);
        Set<String> union = new HashSet<>(ta);
        union.addAll(tb);
        return 0.9 * inter.size() / union.size();
    }
}
