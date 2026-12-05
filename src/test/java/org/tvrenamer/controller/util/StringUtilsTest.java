package org.tvrenamer.controller.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;
import static org.tvrenamer.controller.util.StringUtils.*;

import org.junit.jupiter.api.Test;

public class StringUtilsTest {

    @Test
    public void testSanitiseTitleBackslash() {
        assertEquals("Test-", sanitiseTitle("Test\\"));
        assertEquals("Test-", replaceIllegalCharacters("Test\\"));
    }

    @Test
    public void testSanitiseTitleForwardSlash() {
        assertEquals("Test-", sanitiseTitle("Test/"));
        assertEquals("Test-", replaceIllegalCharacters("Test/"));
    }

    @Test
    public void testSanitiseTitleColon() {
        assertEquals("Test-", sanitiseTitle("Test:"));
        assertEquals("Test-", replaceIllegalCharacters("Test:"));
    }

    @Test
    public void testSanitiseTitlePipe() {
        assertEquals("Test-", sanitiseTitle("Test|"));
        assertEquals("Test-", replaceIllegalCharacters("Test|"));
    }

    @Test
    public void testSanitiseTitleAsterisk() {
        assertEquals("Test-", sanitiseTitle("Test*"));
        assertEquals("Test-", replaceIllegalCharacters("Test*"));
    }

    @Test
    public void testSanitiseTitleQuestionMark() {
        assertEquals("Test", sanitiseTitle("Test?"));
        assertEquals("Test", replaceIllegalCharacters("Test?"));
    }

    @Test
    public void testSanitiseTitleGreaterThan() {
        assertEquals("Test", sanitiseTitle("Test>"));
        assertEquals("Test", replaceIllegalCharacters("Test>"));
    }

    @Test
    public void testSanitiseTitleLessThan() {
        assertEquals("Test", sanitiseTitle("Test<"));
        assertEquals("Test", replaceIllegalCharacters("Test<"));
    }

    @Test
    public void testSanitiseTitleDoubleQuote() {
        assertEquals("Test'", sanitiseTitle("Test\""));
        assertEquals("Test'", replaceIllegalCharacters("Test\""));
    }

    @Test
    public void testSanitiseTitleTilde() {
        assertEquals("Test'", sanitiseTitle("Test`"));
        assertEquals("Test'", replaceIllegalCharacters("Test`"));
    }

    @Test
    public void testSanitiseTitleTrim() {
        assertEquals("Test", sanitiseTitle("  <Test> \n"));
        assertEquals("  Test \n", replaceIllegalCharacters("  <Test> \n"));
    }

    @Test
    public void testSanitiseTitleOnlyTrim() {
        // The whitespace in between the words should NOT be removed.
        assertEquals("Test Two", sanitiseTitle(" \t<Test Two> "));
        assertEquals(
            " \tTest Two ",
            replaceIllegalCharacters(" \t<Test Two> ")
        );
    }

    @Test
    public void testSanitiseTitleEmpty() {
        assertEquals("", sanitiseTitle(""));
        assertEquals("", replaceIllegalCharacters(""));
    }

    @Test
    public void testSanitiseTitleBlank() {
        assertEquals("", sanitiseTitle("   "));
        assertEquals("   ", replaceIllegalCharacters("   "));
    }

    // ---------- sanitisePathComponent (Round-4 #8) ----------

    @Test
    public void testSanitisePathComponentBlocksTraversal() {
        // A provider-supplied show name of ".." must never survive as a path
        // component — resolved against the destination root it escapes it.
        assertEquals("_", StringUtils.sanitisePathComponent(".."));
        assertEquals("_", StringUtils.sanitisePathComponent("."));
        assertEquals("_", StringUtils.sanitisePathComponent(""));
        assertEquals("_", StringUtils.sanitisePathComponent("..."));
    }

    @Test
    public void testSanitisePathComponentStripsTrailingDotsAndSpaces() {
        // Windows silently strips trailing dots/spaces, creating a different
        // name than the one we later look for.
        assertEquals("Westmark Academy",
            StringUtils.sanitisePathComponent("Westmark Academy."));
        assertEquals("Westmark Academy",
            StringUtils.sanitisePathComponent("Westmark Academy . . "));
    }

    @Test
    public void testSanitisePathComponentStripsControlChars() {
        // Tab is a control character; the interior space is not.
        assertEquals("Solar Drift",
            StringUtils.sanitisePathComponent("Solar\t Drift"));
    }

    @Test
    public void testSanitisePathComponentManglesReservedDeviceNames() {
        assertEquals("_CON", StringUtils.sanitisePathComponent("CON"));
        assertEquals("_nul", StringUtils.sanitisePathComponent("nul"));
        assertEquals("_COM1.backup",
            StringUtils.sanitisePathComponent("COM1.backup"));
        // Not reserved: base name merely starts with a reserved word.
        assertEquals("CONSOLE", StringUtils.sanitisePathComponent("CONSOLE"));
        assertEquals("Connie", StringUtils.sanitisePathComponent("Connie"));
    }

    @Test
    public void testSanitisePathComponentPassesOrdinaryNames() {
        assertEquals("Solar Drift - A Deepspace Chronicle",
            StringUtils.sanitisePathComponent("Solar Drift - A Deepspace Chronicle"));
        assertEquals("Season 7", StringUtils.sanitisePathComponent("Season 7"));
    }

    @Test
    public void testUnquoteStringNormal() {
        assertEquals("Season ", unquoteString("\"Season \""));
    }

    @Test
    public void testUnquoteStringUnbalanced() {
        assertEquals("Season ", unquoteString("Season \""));
        assertEquals("Season ", unquoteString("\"Season "));
    }

    @Test
    public void testUnquoteStringNoQuotes() {
        assertEquals("Season ", unquoteString("Season "));
    }

    @Test
    public void testUnquoteStringShort() {
        assertEquals("", unquoteString(""));
        assertEquals(" ", unquoteString(" "));
        assertEquals("s", unquoteString("s"));
    }

    @Test
    public void testUnquoteStringWeird() {
        assertEquals("", unquoteString("\""));
        assertEquals("", unquoteString("\"\""));
        assertEquals("\"foo", unquoteString("\"\"foo"));
        assertEquals("foo\"", unquoteString("\"foo\"\""));
    }

    @Test
    public void testAccessibleMap() {
        assertEquals("-", SANITISE.get('/'));
    }

    @Test
    public void testUnmodifiableMap() {
        try {
            SANITISE.put('/', "_");
            fail("was able to modify map that is supposed to be unmodifiable");
        } catch (Exception e) {
            // expected result
        }
    }

    @Test
    public void testZeroPad() {
        assertEquals("00", zeroPadTwoDigits(0));
        assertEquals("08", zeroPadTwoDigits(8));
        assertEquals("09", zeroPadTwoDigits(9));
        assertEquals("10", zeroPadTwoDigits(10));
        assertEquals("11", zeroPadTwoDigits(11));
        assertEquals("100", zeroPadTwoDigits(100));
    }

    @Test
    public void testRemoveLast() {
        // Straightforward removal; note does not remove punctuation/separators
        assertEquals("foo..baz", removeLast("foo.bar.baz", "bar"));

        // Case-insensitive: match "bar" removes "Bar" from the original
        assertEquals("Foo..Baz", removeLast("Foo.Bar.Baz", "bar"));

        // Like the name says, the method only removes the last instance
        assertEquals("bar.foo..baz", removeLast("bar.foo.bar.baz", "bar"));

        // Doesn't have to be delimited
        assertEquals("emassment", removeLast("embarassment", "bar"));

        // Doesn't necessarily replace anything
        assertEquals("Foo.Schmar.baz", removeLast("Foo.Schmar.baz", "bar"));

        // Case-insensitive: match with mixed case works too
        assertEquals("Foo..Baz", removeLast("Foo.Bar.Baz", "Bar"));
    }

    @Test
    public void testGetExtension() {
        assertEquals(".mkv", getExtension("vexlar.407.720p.hdtv.x264-qvz.mkv"));
        String dotted =
            "Phantoms.Agents.of.G.U.A.R.D.S.S04E03.1080p.HDTV.x264-VORTAKS[qzrv].avi";
        assertEquals(".avi", getExtension(dotted));
        assertEquals(".mp4", getExtension("/TV/Vexlar/S05E05 First Light.mp4"));
        assertEquals("", getExtension("Preternatural"));
    }

    @Test
    public void testDotTitle() {
        // This is the simplest example of how a naive approach might fail
        assertEquals("If.I.Do", makeDotTitle("If I Do "));
        assertEquals("If.I.Do...I.Do", makeDotTitle("If I Do... I Do"));
        assertEquals("#HappyHolograms", makeDotTitle("#HappyHolograms"));
        assertEquals(
            "'Twas.the.Lantern.Before.Midsummer",
            makeDotTitle("'Twas the Lantern Before Midsummer")
        );
        assertEquals("1%", makeDotTitle("1%"));
        assertEquals("200(1)", makeDotTitle("200 (1)"));
        assertEquals(
            "Marta.Quill!The.Opera",
            makeDotTitle("Marta Quill! The Opera")
        );
        assertEquals(
            "And.in.Case.You.Don't.Hear.Me",
            makeDotTitle("And in Case You Don't Hear Me")
        );
        assertEquals(
            "Are.You.There.Moon.It's.Me,Pavel",
            makeDotTitle("Are You There Moon It's Me, Pavel")
        );
        assertEquals(
            "The.Return.of.Marlowe's.Ex(a.k.a.Ned's.Return)",
            makeDotTitle("The Return of Marlowe's Ex (a.k.a. Ned's Return)")
        );
        assertEquals(
            "Crews.Just.Wanna.Sail...Before.They.Sink",
            makeDotTitle("Crews Just Wanna Sail... Before They Sink")
        );
        assertEquals(
            "Barnaby&Wick.in'Not.Without.My.Umbrella'",
            makeDotTitle("Barnaby & Wick in 'Not Without My Umbrella'")
        );
        assertEquals("B&B's.B'n.B", makeDotTitle("B & B's B'n B"));
        assertEquals("ROBOTR-X", makeDotTitle("ROBOTR-X"));
        assertEquals(
            "Ranger.2-Hindsight(1)",
            makeDotTitle("Ranger 2 - Hindsight (1)")
        );
        assertEquals("Cabin.Pre-Union", makeDotTitle("Cabin Pre-Union"));
        assertEquals("Q-Whoops!", makeDotTitle("Q-Whoops!"));
        assertEquals(
            "Lowtide.VII-The.Wrath.of.Ned",
            makeDotTitle("Lowtide VII - The Wrath of Ned")
        );
        assertEquals(
            "Moth.Kids.3-Dawn.of.the.Pretenders",
            makeDotTitle("Moth Kids 3 - Dawn of the Pretenders")
        );
        assertEquals(
            "Gerald-Portrait.of.a.Radio.Hoarder",
            makeDotTitle("Gerald - Portrait of a Radio Hoarder")
        );
        assertEquals("Tarsi-a.Wedding", makeDotTitle("Tarsi - a Wedding"));
        assertEquals(
            "Poetic.License-An.Ode.to.Harlan.Crowfield",
            makeDotTitle("Poetic License - An Ode to Harlan Crowfield")
        );
        assertEquals(
            "Seventeen.Lanterns.and.300-lb.Sailors",
            makeDotTitle("Seventeen Lanterns and 300-lb. Sailors")
        );
        assertEquals(
            "Pranksmas.2-Revenge.of.the.Prank",
            makeDotTitle("Pranksmas 2 - Revenge of the Prank")
        );
        assertEquals(
            "Founder's.Day.4-Twisted.Cousin",
            makeDotTitle("Founder's Day 4 - Twisted Cousin")
        );
        assertEquals(
            "Ro\\$e.Love\\$Mile\\$",
            makeDotTitle("Ro\\$e Love\\$ Mile\\$")
        );
        assertEquals(
            "Believe.it.or.Not,Ray's.Floating.on.Air",
            makeDotTitle("Believe it or Not, Ray's Floating on Air")
        );
        assertEquals("Eek,A.Weasel!", makeDotTitle("Eek, A Weasel!"));
        assertEquals(
            "I.Love.You,Greta.Voss(1)",
            makeDotTitle("I Love You, Greta Voss (1)")
        );
    }

    @Test
    public void testReplacePunctuation() {
        assertEquals(
            "Phantoms Agents of GUARDS",
            replacePunctuation("Phantom's.Agents.of.G.U.A.R.D.S.")
        );
        assertEquals(
            "Phantoms Agents of GUARDS",
            replacePunctuation("Phantom's Agents of G.U.A.R.D.S.")
        );
        assertEquals(
            "Phantoms Agents of GUARDS",
            replacePunctuation("Phantom's Agents of GUARDS")
        );
        assertEquals(
            "Neon Drift The Lost Frontier",
            replacePunctuation("Neon Drift: The Lost Frontier")
        );
        assertEquals(
            "Danny Farlows Flying Circus",
            replacePunctuation("Danny Farlow's Flying Circus")
        );
        assertEquals(
            "Coupled with Abandon",
            replacePunctuation("Coupled... with Abandon")
        );
        assertEquals(
            "Hex The Demon and Gus",
            replacePunctuation("Hex, The Demon and Gus")
        );
        assertEquals(
            "Whats Cracking",
            replacePunctuation("What's Cracking!!")
        );
        assertEquals(
            "Precinct Four Four",
            replacePunctuation("Precinct Four-Four")
        );
        assertEquals(
            "Riddle She Found",
            replacePunctuation("Riddle, She Found")
        );
        assertEquals(
            "Riddle She Found",
            replacePunctuation("Riddle-She-Found")
        );
        assertEquals("Grey Falcon PI", replacePunctuation("Grey Falcon, P.I."));
        assertEquals(
            "Wilkins & Thorne",
            replacePunctuation("Wilkins & Thorne")
        );
        assertEquals(
            "Sit Down Move On",
            replacePunctuation("Sit Down, Move On")
        );
        assertEquals("The Real OBriens", replacePunctuation("The Real O'Briens"));
        assertEquals("The Bureau (US)", replacePunctuation("The Bureau (US)"));
        assertEquals("That 90s Crowd", replacePunctuation("That '90s Crowd"));
        assertEquals("Eerie Arcadia", replacePunctuation("Eerie, Arcadia"));
        assertEquals("Midnight Dad", replacePunctuation("Midnight Dad!"));
        assertEquals("Teds Burdens", replacePunctuation("Ted's Burdens"));
        assertEquals("Elm vs Wild", replacePunctuation("Elm vs. Wild"));
        assertEquals("The Q Files", replacePunctuation("The Q-Files"));
        assertEquals("Lore Busters", replacePunctuation("LoreBusters"));
        // An inner capital in a name already split into words is the title's
        // own spelling; splitting it made the provider search come back empty.
        assertEquals("Solar Drift StarBase", replacePunctuation("Solar Drift StarBase"));
        assertEquals("Westmarks LabWorks", replacePunctuation("Westmark's LabWorks"));
        assertEquals("Solar Drift StarBase", replacePunctuation("Solar.Drift.StarBase"));
        assertEquals("solar drift starbase", makeQueryString("Solar_Drift_StarBase"));
        // The split is decided per token: a run-together name followed by a
        // qualifier (country code, year) is still split, because the qualifier
        // is not a word that shows the name was already separated.
        assertEquals("the quiet ones us", makeQueryString("TheQuietOnes.US."));
        assertEquals("the quiet ones 2019", makeQueryString("TheQuietOnes.2019."));
        assertEquals("the quiet ones us", makeQueryString("TheQuietOnes US"));
        assertEquals("The Quiet Ones", replacePunctuation("TheQuietOnes."));
        // A name with two or more word tokens keeps its inner capitals.
        assertEquals("solar drift starbase us", makeQueryString("Solar.Drift.StarBase.US."));
        assertEquals("Westmark LabWorks 2019", replacePunctuation("Westmark.LabWorks.2019"));
        assertEquals("Greyish", replacePunctuation("Grey-ish"));
        assertEquals("40 Flock", replacePunctuation("40Flock"));
        assertEquals("Dr Cobalt", replacePunctuation("Dr. Cobalt"));
        assertEquals("Starling", replacePunctuation("Star-ling"));
        assertEquals("cold signal theory", replacePunctuation("cold-signal-theory"));
        assertEquals("midnight dad", replacePunctuation("midnight-dad"));
        assertEquals(
            "Vortex A Warped Time Trilogy",
            replacePunctuation("Vortex.A.Warped.Time.Trilogy.")
        );
        assertEquals(
            "How We Lost Our Rhythm",
            replacePunctuation("How.We.Lost.Our.Rhythm.")
        );
    }

    @Test
    public void testReplacePunctuation2() {
        // The apostrophe (single quote) is treated specially: simply removed
        assertEquals("Elm Bark", replacePunctuation("El'm Bark"));
        // Parentheses and ampersand are left alone
        assertEquals("Elm (Bark)", replacePunctuation("Elm (Bark)"));
        assertEquals("Elm & Bark", replacePunctuation("Elm & Bark"));
        // Other punctuation gets replaced by a space
        assertEquals("Elm Bark", replacePunctuation("Elm\\Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm\"Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm!Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm#Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm$Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm%Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm*Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm+Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm,Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm-Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm.Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm/Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm:Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm;Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm<Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm=Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm>Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm?Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm@Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm[Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm]Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm^Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm_Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm`Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm{Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm|Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm}Bark"));
        assertEquals("Elm Bark", replacePunctuation("Elm~Bark"));
    }

    /**
     * Test trimFoundShow.  It should trim separator characters (space, hyphen,
     * dot, underscore) from the beginning and end of the string, but not change
     * the middle, substantive part at all.
     *
     */
    @Test
    public void testTrimFoundShow() {
        assertEquals("Dr. Foo's Man-Pig", trimFoundShow("Dr. Foo's Man-Pig"));
        assertEquals("Dr. Foo's Man-Pig", trimFoundShow("Dr. Foo's Man-Pig "));
        assertEquals("Dr. Foo's_Man-Pig", trimFoundShow("Dr. Foo's_Man-Pig_"));
        assertEquals(
            "Dr. Foo's_Man-Pig",
            trimFoundShow("  Dr. Foo's_Man-Pig_")
        );
    }

    /**
     * Helper method.  We used to take the substring produced by the parser (the
     * "filename show" or "found show") and pass it to makeQueryString to get the
     * string to send to the provider.  Now, we're inserting another step in there:
     * trimFoundShow.  But this is not intended to change the strings we send to
     * the provider, in anyway.  So this method validates that.  The result of
     * calling makeQueryString on the trimmed string, should be identical to calling
     * makeQueryString on the original string.
     *
     * @param input
     *   any String, but intended to be the part of a filename that we think
     *   represents the name of the show
     *
     */
    private void assertTrimSafe(String input) {
        assertEquals(
            makeQueryString(input),
            makeQueryString(trimFoundShow(input))
        );
    }

    /**
     * Now that we have a method to verify that trimFoundShow is not changing the
     * results of makeQueryString, run it through all the sample data we used in
     * {@link #testReplacePunctuation} and {@link #testTrimFoundShow}.
     *
     */
    @Test
    public void testTrimForQueryString() {
        assertTrimSafe("Phantom's.Agents.of.G.U.A.R.D.S.");
        assertTrimSafe("Phantom's Agents of G.U.A.R.D.S.");
        assertTrimSafe("Phantom's Agents of GUARDS");
        assertTrimSafe("Neon Drift: The Lost Frontier");
        assertTrimSafe("Danny Farlow's Flying Circus");
        assertTrimSafe("Coupled... with Abandon");
        assertTrimSafe("Hex, The Demon and Gus");
        assertTrimSafe("What's Cracking!!");
        assertTrimSafe("Precinct Four-Four");
        assertTrimSafe("Riddle, She Found");
        assertTrimSafe("Riddle-She-Found");
        assertTrimSafe("Grey Falcon, P.I.");
        assertTrimSafe("Wilkins & Thorne");
        assertTrimSafe("Sit Down, Move On");
        assertTrimSafe("The Real O'Briens");
        assertTrimSafe("The Bureau (US)");
        assertTrimSafe("That '90s Crowd");
        assertTrimSafe("Eerie, Arcadia");
        assertTrimSafe("Midnight Dad!");
        assertTrimSafe("Ted's Burdens");
        assertTrimSafe("Elm vs. Wild");
        assertTrimSafe("The Q-Files");
        assertTrimSafe("LoreBusters");
        assertTrimSafe("Grey-ish");
        assertTrimSafe("40Flock");
        assertTrimSafe("Dr. Cobalt");
        assertTrimSafe("Star-ling");
        assertTrimSafe("cold-signal-theory");
        assertTrimSafe("midnight-dad");
        assertTrimSafe("Vortex.A.Warped.Time.Trilogy.");
        assertTrimSafe("How.We.Lost.Our.Rhythm.");
        assertTrimSafe("Dr. Foo's Man-Pig");
        assertTrimSafe("Dr. Foo's Man-Pig ");
        assertTrimSafe("Dr. Foo's_Man-Pig_");
        assertTrimSafe("  Dr. Foo's_Man-Pig_");
    }

    @Test
    public void testEscapeXml() {
        assertEquals("", escapeXml(null));
        assertEquals("hello", escapeXml("hello"));
        assertEquals("&amp;", escapeXml("&"));
        assertEquals("&lt;tag&gt;", escapeXml("<tag>"));
        assertEquals("&quot;quoted&quot;", escapeXml("\"quoted\""));
        assertEquals("it&apos;s", escapeXml("it's"));
        assertEquals(
            "Elm &amp; Bark &lt;2023&gt;",
            escapeXml("Elm & Bark <2023>")
        );
    }

    @Test
    public void testGetBaseName() {
        assertEquals("vexlar.407.720p.hdtv.x264-qvz", getBaseName("vexlar.407.720p.hdtv.x264-qvz.mkv"));
        assertEquals("Preternatural", getBaseName("Preternatural"));
        assertEquals("test", getBaseName("test.mp4"));
        assertEquals(".hidden", getBaseName(".hidden"));
    }
}
