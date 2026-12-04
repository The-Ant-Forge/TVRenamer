package org.tvrenamer.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.tvrenamer.model.EpisodePlacement;
import org.tvrenamer.model.EpisodeTestData;
import org.tvrenamer.model.FileEpisode;

/**
 * There are three major steps to turning a filename into real show information.
 *
 * First is we parse the filename, and attempt to identify the parts of the
 * filename that represent the show name, the season number, the episode
 * number, and possibly the screen resolution.  For the substring that we think
 * identifies the show name, we normalize it somewhat.  We replace punctuation
 * and lower-case the name.
 *
 * We refer to the season/episode combination as the episode "placement".
 *
 * The method "testParseFileName" in this file tests that functionality.  Each
 * line of the test input has a filename, and the expected values for show name,
 * placement, and resolution.  The method parses the filename and verifies the
 * values are as expected.
 *
 * The next step is to take the normalized string and send it to the
 * provider to try to figure out which show this is actually referring to.
 * The provider might return any number of results, including zero.  If
 * it returns more than one, we try to select the right one.
 *
 * Once we have identified the actual show, then we use the placement
 * information to look up the actual episode.
 *
 * The method testDownloadAndRename tests the second and third steps.  The
 * static data provided includes the expected episode title, and the test
 * obtains the episode title from the provider and verifies that it is as
 * we expected.
 *
 * (A potential fourth step would be to actually rename the file based on
 * the information from the provider.  Despite the name of the test, this
 * file does not test the actual renaming.)
 *
 * Multi-episode note:
 * TVRenamer supports some "single file contains multiple episodes" patterns
 * (e.g., S01E04E05, S02E04-E06, S02E04-06). When parsed, the placement should
 * use the lowest episode (A), and the multi-episode span (A..B) is stored on
 * the FileEpisode for later "(A-B)" title suffix handling.
 */
public class FilenameParserTest {

    private static final List<EpisodeTestData> values = new LinkedList<>();

    @BeforeAll
    public static void setupValuesThreeDigits() {
        // This should be parsed as episode 105, not episode 10
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("The.Nightly.Desk.S22E105.R.J.Calloway.HDTV.x264")
                .filenameShow("The.Nightly.Desk")
                .seasonNumString("22")
                .episodeNumString("105")
                .build()
        );
    }

    @BeforeAll
    public static void setupValuesBug20() {
        // See Issue #20
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Hollowfield/hollowfield.s23e233.pdtv.xvid-qz.txt")
                .filenameShow("hollowfield")
                .seasonNumString("23")
                .episodeNumString("233")
                .build()
        );
    }

    @BeforeAll
    public static void setupValuesNotThreeDigits() {
        // Make sure this is parsed as episode 14, not episode 142
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Galaxion.S07E14.2-D Blacktop.HDTV.x264")
                .filenameShow("Galaxion")
                .seasonNumString("07")
                .episodeNumString("14")
                .build()
        );
    }

    @BeforeAll
    public static void setupValuesMultiEpisodeExplicitList() {
        // Multi-episode explicit list in a single file: S01E04E05 => select E04
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("The.Warden.S04E01E07.Copper.Linings.mkv")
                .filenameShow("The.Warden")
                .seasonNumString("04")
                .episodeNumString("01")
                .build()
        );

        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Show.Name.S01E04E05.mkv")
                .filenameShow("Show.Name")
                .seasonNumString("01")
                .episodeNumString("04")
                .build()
        );

        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Show.Name.S01E04E05E06.mkv")
                .filenameShow("Show.Name")
                .seasonNumString("01")
                .episodeNumString("04")
                .build()
        );
    }

    @BeforeAll
    public static void setupValuesMultiEpisodeRanges() {
        // Multi-episode inclusive range in a single file: S02E04-E06 => select E04
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Show.Name.S02E04-E06.mkv")
                .filenameShow("Show.Name")
                .seasonNumString("02")
                .episodeNumString("04")
                .build()
        );

        // Short range form: S02E04-06 => select E04
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Show.Name.S02E04-06.mkv")
                .filenameShow("Show.Name")
                .seasonNumString("02")
                .episodeNumString("04")
                .build()
        );
    }

    @BeforeAll
    public static void setupValuesThreeDigitSeason() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Harbor Homes Abroad.S103E02.mkv")
                .filenameShow("Harbor Homes Abroad")
                .seasonNumString("103")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValuesLongThreeDigitSeason() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Harbor Homes Abroad " + "Season 103 Episode 2.mkv"
                )
                .filenameShow("Harbor Homes Abroad")
                .seasonNumString("103")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValuesDotThreeDigitSeason() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Harbor.Homes.Abroad." + "s103.e02.mkv")
                .filenameShow("Harbor.Homes.Abroad")
                .seasonNumString("103")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues01() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("crown.of.embers.5x01.mp4")
                .filenameShow("crown.of.embers")
                .seasonNumString("5")
                .episodeNumString("1")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues02() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("36.s08.e01.720p.hdtv.x264-zorvane.mkv")
                .filenameShow("36")
                .seasonNumString("8")
                .episodeNumString("1")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues02a() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "MyShows/drama/widescreen/36/8x21.720p.hdtv.x264-zorvane.mkv"
                )
                .filenameShow("36")
                .seasonNumString("8")
                .episodeNumString("21")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues03() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("36.S07.E18.720p.BlueRay.x264-ZoRRAKS.mkv")
                .filenameShow("36")
                .seasonNumString("7")
                .episodeNumString("18")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues04() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "iron.circuit.2010.s01.e02.720p.hdtv.x264-3qx.mkv"
                )
                .filenameShow("iron.circuit.2010")
                .seasonNumString("1")
                .episodeNumString("2")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues05() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("harlan.407.720p.hdtv.x264-qvz.mkv")
                .filenameShow("harlan")
                .seasonNumString("4")
                .episodeNumString("7")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues06() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("KRV.S10E01.DVDRip.XviD-K0Z7DVD.avi")
                .filenameShow("KRV")
                .seasonNumString("10")
                .episodeNumString("1")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues07() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Haze.S06E05.Lighthouse.DD51.720p.WEB-DL.AVC-ZORiAX.mkv"
                )
                .filenameShow("Haze")
                .seasonNumString("6")
                .episodeNumString("5")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues08() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "outpost.13.s1e01.720p.hdtv.x264-quillmark.mkv"
                )
                .filenameShow("outpost.13")
                .seasonNumString("1")
                .episodeNumString("1")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues09() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("three.pine.creek.s07e14.hdtv.xvid-zvk.avi")
                .filenameShow("three.pine.creek")
                .seasonNumString("7")
                .episodeNumString("14")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues10() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("rumor.mill.s03e15.hdtv.xvid-zvk.avi")
                .filenameShow("rumor.mill")
                .seasonNumString("3")
                .episodeNumString("15")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues11() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("brookhollow.s09e14.hdtv.xvid-qzo.avi")
                .filenameShow("brookhollow")
                .seasonNumString("9")
                .episodeNumString("14")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues12() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("brookhollow.s09e15.hdtv.xvid-3qx.avi")
                .filenameShow("brookhollow")
                .seasonNumString("9")
                .episodeNumString("15")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues13() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "the.long.dark.hours.s03e18.720p.hdtv.x264-vwq.mkv"
                )
                .filenameShow("the.long.dark.hours")
                .seasonNumString("3")
                .episodeNumString("18")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues14() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("bastion.2009.s01e09.720p.hdtv.x264-vwq.mkv")
                .filenameShow("bastion.2009")
                .seasonNumString("1")
                .episodeNumString("9")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues15() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("/TV/Vortex/S05E05 First Light.mkv")
                .filenameShow("Vortex")
                .seasonNumString("5")
                .episodeNumString("5")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues16() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("/TV/Haze/Haze [2x07].mkv")
                .filenameShow("Haze [")
                .seasonNumString("2")
                .episodeNumString("7")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues161() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("/TV/Haze/2x07.mkv")
                .filenameShow("Haze")
                .seasonNumString("2")
                .episodeNumString("7")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues17() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Suburban.Pop.S09E17.HDTV.x264-3QX.mp4")
                .filenameShow("Suburban.Pop")
                .seasonNumString("9")
                .episodeNumString("17")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues18() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Coastlandia.S07E04.HDTV.x264-3QX.mp4")
                .filenameShow("Coastlandia")
                .seasonNumString("7")
                .episodeNumString("4")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues19() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Quantaline.S03E07.HDTV.x264-3QX.mp4")
                .filenameShow("Quantaline")
                .seasonNumString("3")
                .episodeNumString("7")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues20() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Glassworks.S02E23.HDTV.x264-ZUB.mp4")
                .filenameShow("Glassworks")
                .seasonNumString("2")
                .episodeNumString("23")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues21() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Neighborhood.Pal.S12E19.HDTV.x264-3QX.mp4")
                .filenameShow("Neighborhood.Pal")
                .seasonNumString("12")
                .episodeNumString("19")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues22() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Ember.S01E01.HDTV.x264-3QX.mp4")
                .filenameShow("Ember")
                .seasonNumString("1")
                .episodeNumString("1")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues23() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Moths.S03E11.HDTV.x264-VORTAKS.mp4")
                .filenameShow("Moths")
                .seasonNumString("3")
                .episodeNumString("11")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues24() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Dread.S03E19.HDTV.x264-ZUB.mp4")
                .filenameShow("Dread")
                .seasonNumString("3")
                .episodeNumString("19")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues25() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Tower.Of.Glass.2013.S01E06.HDTV.x264-ZEPHRA.mp4"
                )
                .filenameShow("Tower.Of.Glass.2013")
                .seasonNumString("1")
                .episodeNumString("6")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues26() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Recent.Kinfolk.S05E12.HDTV.x264-QUARTZLINE.mp4")
                .filenameShow("Recent.Kinfolk")
                .seasonNumString("5")
                .episodeNumString("12")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues27() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Odd.Fellow.S03E23.HDTV.x264-ZUB.mp4")
                .filenameShow("Odd.Fellow")
                .seasonNumString("3")
                .episodeNumString("23")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues28() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Medic.Rosie.S06E04.HDTV.x264-3QX.mp4")
                .filenameShow("Medic.Rosie")
                .seasonNumString("6")
                .episodeNumString("4")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues29() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Hatchlings - S05E01.mp4")
                .filenameShow("Hatchlings")
                .seasonNumString("5")
                .episodeNumString("1")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues30() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Sovereign.2013.S01E20.HDTV.x264-3QX.mp4")
                .filenameShow("Sovereign.2013")
                .seasonNumString("1")
                .episodeNumString("20")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues31() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Clockwork.Goose.S07E04.PROPER.HDTV.x264-Q7Z.mp4")
                .filenameShow("Clockwork.Goose")
                .seasonNumString("7")
                .episodeNumString("4")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues32() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Nightwatcher.S09E21.HDTV.x264-ZUB.mp4")
                .filenameShow("Nightwatcher")
                .seasonNumString("9")
                .episodeNumString("21")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues33() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("The.Couriers.2013.S02E10.HDTV.x264-ZUB.mp4")
                .filenameShow("The.Couriers.2013")
                .seasonNumString("2")
                .episodeNumString("10")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues34() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("The.Long.Dark.Hours.S07E23.HDTV.x264-ZUB.mp4")
                .filenameShow("The.Long.Dark.Hours")
                .seasonNumString("7")
                .episodeNumString("23")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues35() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("The.Kind.Neighbor.S05E20.HDTV.x264-ZUB.mp4")
                .filenameShow("The.Kind.Neighbor")
                .seasonNumString("5")
                .episodeNumString("20")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues36() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "The.Restless.Tide.S04E16.PROPER.HDTV.x264-3QX.mp4"
                )
                .filenameShow("The.Restless.Tide")
                .seasonNumString("4")
                .episodeNumString("16")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues37() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Sarge.S03E05.HDTV.x264-VORTAKS.mp4")
                .filenameShow("Sarge")
                .seasonNumString("3")
                .episodeNumString("5")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues38() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Wizards.of.West.Bay.S01E01.PROPER.HDTV.x264-3QX.mp4"
                )
                .filenameShow("Wizards.of.West.Bay")
                .seasonNumString("1")
                .episodeNumString("1")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues39() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Outpost.13.S05E04.HDTV.x264-3QX.mp4")
                .filenameShow("Outpost.13")
                .seasonNumString("5")
                .episodeNumString("4")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues40() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("the.150.208.hdtv-zub.mp4")
                .filenameShow("the.150")
                .seasonNumString("2")
                .episodeNumString("8")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues41() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x01.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("1")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues42() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x02.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("2")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues43() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x03.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("3")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues44() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x04.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("4")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues45() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x05.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("5")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues46() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x06.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("6")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues47() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x07.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("7")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues48() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x08.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("8")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues49() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x09.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("9")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues50() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x10.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("10")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues51() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x11.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("11")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues52() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x12.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("12")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues53() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x13.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("13")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues54() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("glowmoth.1x14.hdtv-zub.mp4")
                .filenameShow("glowmoth")
                .seasonNumString("1")
                .episodeNumString("14")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues55() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Push.Forward.S01E01.Mini.720p.HDTV.DD5.1.x264.mkv"
                )
                .filenameShow("Push.Forward")
                .seasonNumString("1")
                .episodeNumString("1")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues56() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("fair.and.square.pdq.1705.hdtv-zub")
                .filenameShow("fair.and.square.pdq")
                .seasonNumString("17")
                .episodeNumString("05")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues57() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("qmrt.1304.hdtv-zub")
                .filenameShow("qmrt")
                .seasonNumString("13")
                .episodeNumString("04")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues58() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Hallorans.Agents.of.S.T.O.R.E.D.S03E03.HDTV.x264-GLYNT"
                )
                .filenameShow("Hallorans.Agents.of.S.T.O.R.E.D")
                .seasonNumString("3")
                .episodeNumString("3")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues59() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Hallorans.Agents.of.S.T.O.R.E.D.S03E10.HDTV.x264-VORTAKS"
                )
                .filenameShow("Hallorans.Agents.of.S.T.O.R.E.D")
                .seasonNumString("3")
                .episodeNumString("10")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues60() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Tap.Dash.S06E01.720p.HDTV.X264-QUILLMARK.mkv")
                .filenameShow("Tap.Dash")
                .seasonNumString("6")
                .episodeNumString("1")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues61() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "The.Long.Dark.Hours.S10E04.720p.HDTV.X264-QUILLMARK[qzrv].mkv"
                )
                .filenameShow("The.Long.Dark.Hours")
                .seasonNumString("10")
                .episodeNumString("4")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues62() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Specter.S02E03.720p.HDTV.X264-QUILLMARK[qzrv].mkv"
                )
                .filenameShow("Specter")
                .seasonNumString("2")
                .episodeNumString("3")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues63() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Hallorans.Agents.of.S.T.O.R.E.D.S04E03.1080p.HDTV.x264-VORTAKS[qzrv].mkv"
                )
                .filenameShow("Hallorans.Agents.of.S.T.O.R.E.D")
                .seasonNumString("4")
                .episodeNumString("3")
                .episodeResolution("1080p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues64() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Nightwatcher.S11E22.1080p.HDTV.X264-QUILLMARK[qzrv].mkv"
                )
                .filenameShow("Nightwatcher")
                .seasonNumString("11")
                .episodeNumString("22")
                .episodeResolution("1080p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues65() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Nightwatcher.S11E22.HDTV.X264-QUILLMARK.720p.[qzrv].mkv"
                )
                .filenameShow("Nightwatcher")
                .seasonNumString("11")
                .episodeNumString("22")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues66() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Station.Null.S01E01.480p.HDTV.X264-QUILLMARK[qzrv].mkv"
                )
                .filenameShow("Station.Null")
                .seasonNumString("1")
                .episodeNumString("1")
                .episodeResolution("480p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues67() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("VKTF.S14E04.720p.HDTV.X264-QUILLMARK[qzrv].mkv")
                .filenameShow("VKTF")
                .seasonNumString("14")
                .episodeNumString("4")
                .episodeResolution("720p")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues68() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Tripletons.S01E02.Triplegious.avi")
                .filenameShow("Tripletons")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues69() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Tripletons/S01E02.Triplegious.avi")
                .filenameShow("Tripletons")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues70() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Tripletons/versions/S01E02.Triplegious.avi")
                .filenameShow("Tripletons")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues71() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Tripletons/versions/S01E02.Triplegious~2.avi")
                .filenameShow("Tripletons")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues72() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Tripletons/Season1/versions/S01E02.Triplegious~9.avi"
                )
                .filenameShow("Tripletons")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues73() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Tripletons/Season01/versions/S01E02.Triplegious~4.avi"
                )
                .filenameShow("Tripletons")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues74() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Tripletons.Season01/S01E02.Triplegious.avi")
                .filenameShow("Tripletons")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues75() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Tripletons/s01/1x02.Triplegious.avi")
                .filenameShow("Tripletons")
                .seasonNumString("1")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues76() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Tripletons/01x02.Triplegious.avi")
                .filenameShow("Tripletons")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues77() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Videos/TVShows/Fullscreen/LiveAction/Tripletons/" +
                        "Season01/S01E02.Triplegious.avi"
                )
                .filenameShow("Tripletons")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues78() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Tripletons/Tripletons.Season01/s01/" +
                        "versions/season1/S01E02.Triplegious~7.avi"
                )
                .filenameShow("Tripletons")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues79() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("QHV.S01E03.September.22.1991.mp4")
                .filenameShow("QHV")
                .seasonNumString("01")
                .episodeNumString("03")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues80() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("QHV.S01E03.September.22.1991.1991.09.22.mp4")
                .filenameShow("QHV")
                .seasonNumString("01")
                .episodeNumString("03")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues81() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "The Long Dark Hours - S04E09 - The 2003 Calibration.mkv"
                )
                .filenameShow("The Long Dark Hours")
                .seasonNumString("04")
                .episodeNumString("09")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues82() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "The Long Dark Hours - S04E09 - The 2003 Calibration - 2015-10-12.mkv"
                )
                .filenameShow("The Long Dark Hours")
                .seasonNumString("04")
                .episodeNumString("09")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues83() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Bowyer.2009.S01E02.Drill.Day.mp4")
                .filenameShow("Bowyer.2009")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues84() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Bowyer (2009)/S01E02 Drill Day.mp4")
                .filenameShow("Bowyer (2009)")
                .seasonNumString("1")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues85() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Bowyer (2009)/Bowyer (2009) S01E02 Drill Day 2010.01.14.mp4"
                )
                .filenameShow("Bowyer (2009)")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues86() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Bowyer (2009)/S01E02 Drill Day 2010.01.14.mp4"
                )
                .filenameShow("Bowyer (2009)")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues87() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Bowyer.2009.S01E02.Drill.Day.2010.01.14.mp4")
                .filenameShow("Bowyer.2009")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues88() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Bowyer (2009) - S01E02 - Drill Day - 2010.01.14.mp4"
                )
                .filenameShow("Bowyer (2009)")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues89() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Bowyer (2009) S01E02 Drill Day 2010.01.14.mp4"
                )
                .filenameShow("Bowyer (2009)")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues90() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Bowyer.2009.S01E02.mp4")
                .filenameShow("Bowyer.2009")
                .seasonNumString("01")
                .episodeNumString("02")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues91() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("Clinks.S09E21.Its.A.Splendid.Wife.avi")
                .filenameShow("Clinks")
                .seasonNumString("09")
                .episodeNumString("21")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues92() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Clinks - S09E21 - It's a Splendid Wife - 1991.02.28.avi"
                )
                .filenameShow("Clinks")
                .seasonNumString("09")
                .episodeNumString("21")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues93() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Clinks S09E21 It's a Splendid Wife 1991.02.28.avi"
                )
                .filenameShow("Clinks")
                .seasonNumString("09")
                .episodeNumString("21")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues94() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Clinks.S09E21.Its.A.Splendid.Wife.1991.02.28.avi"
                )
                .filenameShow("Clinks")
                .seasonNumString("09")
                .episodeNumString("21")
                .build()
        );
    }

    @BeforeAll
    public static void setupValues95() {
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename("/TV/Vortex/407.Slack.Tide.hdtv.x264-qvz.mkv")
                .filenameShow("Vortex")
                .seasonNumString("4")
                .episodeNumString("07")
                .build()
        );
    }

    @BeforeAll
    public static void setupValuesUnderscoreSeries() {
        // Show_Series_X_-_YY._Title_ID_quality
        // The "_Series_" keyword is the anchor; everything before it is the show name.
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Quiet_Testimony_Series_1_-_04._Long_Hours_Short_Days_Part_2_p032kjnx_original"
                )
                .filenameShow("Quiet_Testimony")
                .seasonNumString("1")
                .episodeNumString("04")
                .build()
        );
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Quiet_Testimony_Series_6_-_02._Aftershock_Part_2_p02mb2lc_editorial"
                )
                .filenameShow("Quiet_Testimony")
                .seasonNumString("6")
                .episodeNumString("02")
                .build()
        );
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Quiet_Testimony_Series_4_-_03._A_Sort_of_Fairness_Part_2_p036g84b_original"
                )
                .filenameShow("Quiet_Testimony")
                .seasonNumString("4")
                .episodeNumString("03")
                .build()
        );
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Quiet_Testimony_Series_3_-_08._Sisters_in_Step_Part_2_p032kjwd_editorial"
                )
                .filenameShow("Quiet_Testimony")
                .seasonNumString("3")
                .episodeNumString("08")
                .build()
        );
        // Cases that previously failed — PIDs with digits that confused generic patterns
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Quiet_Testimony_Series_2_-_01._Salt_Dust_and_Rain_Part_1_p02zy1cj_original"
                )
                .filenameShow("Quiet_Testimony")
                .seasonNumString("2")
                .episodeNumString("01")
                .build()
        );
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Quiet_Testimony_Series_10_-_10._Rift_Part_2_b007ch75_original"
                )
                .filenameShow("Quiet_Testimony")
                .seasonNumString("10")
                .episodeNumString("10")
                .build()
        );
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Quiet_Testimony_Series_1_-_02._Hidden_Truths_Part_2_p032kjns_technical"
                )
                .filenameShow("Quiet_Testimony")
                .seasonNumString("1")
                .episodeNumString("02")
                .build()
        );
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Quiet_Testimony_Series_3_-_05._Split_Allegiances_Part_1_p032kjw6_original"
                )
                .filenameShow("Quiet_Testimony")
                .seasonNumString("3")
                .episodeNumString("05")
                .build()
        );
        values.add(
            new EpisodeTestData.Builder()
                .inputFilename(
                    "Quiet_Testimony_Series_5_-_02._The_Long_Voyage_Part_2_p032kkwj_original"
                )
                .filenameShow("Quiet_Testimony")
                .seasonNumString("5")
                .episodeNumString("02")
                .build()
        );
    }

    @Test
    public void testParseFileName() {
        for (EpisodeTestData testInput : values) {
            String input = testInput.inputFilename;
            FileEpisode retval = new FileEpisode(input);
            FilenameParser.parseFilename(retval);
            EpisodePlacement retPlacement = retval.getEpisodePlacement();

            assertTrue(retval.wasParsed(), "unable to parse:<[" + input + "]>");
            assertEquals(
                testInput.filenameShow,
                retval.getFilenameShow(),
                "On input:<[" + input + "]>, for filenameShow,"
            );

            assertEquals(
                Integer.parseInt(testInput.seasonNumString),
                retPlacement.season(),
                "On input:<[" + input + "]>, for season,"
            );
            assertEquals(
                Integer.parseInt(testInput.episodeNumString),
                retPlacement.episode(),
                "On input:<[" + input + "]>, for episode,"
            );
            assertEquals(
                testInput.episodeResolution,
                retval.getFilenameResolution(),
                "On input:<[" + input + "]>, for resolution,"
            );
        }
    }
}
