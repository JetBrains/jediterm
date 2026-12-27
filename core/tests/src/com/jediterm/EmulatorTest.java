package com.jediterm;

import com.jediterm.core.Color;
import com.jediterm.core.util.CellPosition;
import com.jediterm.terminal.ArrayTerminalDataStream;
import com.jediterm.terminal.CursorShape;
import com.jediterm.terminal.emulator.ColorPalette;
import com.jediterm.terminal.emulator.JediEmulator;
import com.jediterm.terminal.model.TerminalLinesUtilKt;
import com.jediterm.terminal.model.TerminalTextBuffer;
import com.jediterm.util.TestSession;
import org.jetbrains.annotations.NotNull;
import org.junit.Assert;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * @author traff
 */
public class EmulatorTest extends EmulatorTestAbstract {
  public void testRepeatPrecedingCharacter() throws IOException {
    TestSession session = new TestSession(20, 2);
    session.process("\033[3bab\033[2bc\033[bd\033[0b \033[2b!");
    assertEquals("abbbccdd   !", session.getTerminalTextBuffer().getLine(0).getText());
  }

  public void testRepeatRequiresImmediatelyPrecedingAscii() throws IOException {
    TestSession session = new TestSession(20, 2);
    session.process("a\007\033[2bb\033[0m\033[2bcé\033[2bd\033[b\033[2b");
    assertEquals("abcédd", session.getTerminalTextBuffer().getLine(0).getText());
  }

  public void testRepeatRejectsInvalidAndExcessiveCounts() throws IOException {
    for (String parameter : List.of("?2", ">2", "2 ", "2;3", "2:3", ";2", "65536", "4294967298", "9".repeat(100))) {
      TestSession session = new TestSession(10, 2);
      session.process("x\033[" + parameter + "by");
      assertEquals(parameter, "xy", session.getTerminalTextBuffer().getLine(0).getText());
    }
  }

  public void testRepeatPreservesEmbeddedControls() throws IOException {
    TestSession session = new TestSession(10, 2);
    session.process("ab\033[2\rbZ");
    assertEquals("Zb", session.getTerminalTextBuffer().getLine(0).getText());
  }

  public void testRepeatDoesNotReplayIncompleteEscape() throws IOException {
    TestSession session = new TestSession(10, 2);
    session.process("x\033[2\033bZ");
    assertEquals("xZ", session.getTerminalTextBuffer().getLine(0).getText());
  }

  public void testRepeatMaximumCount() throws IOException {
    TestSession session = new TestSession(256, 3);
    session.process("x\033[65535b");
    assertEquals("x".repeat(256), session.getTerminalTextBuffer().getLine(2).getText());
    session.assertCursorPosition(257, 3);
  }

  public void testRepeatWithoutAutoWrapMatchesLiteralInput() throws IOException {
    TestSession literal = new TestSession(5, 2);
    TestSession repeated = new TestSession(5, 2);
    literal.process("\033[?7lab" + "x".repeat(7));
    repeated.process("\033[?7labx\033[6b");
    assertEquals(literal.getTerminalTextBuffer().getScreenLines(), repeated.getTerminalTextBuffer().getScreenLines());
  }

  public void testRepeatWrapsOnlyWhenMoreTextArrives() throws IOException {
    TestSession session = new TestSession(5, 3);
    session.process("abc\033[7b");
    TerminalTextBuffer buffer = session.getTerminalTextBuffer();
    assertEquals("abccc", buffer.getLine(0).getText());
    assertTrue(buffer.getLine(0).isWrapped());
    assertEquals("ccccc", buffer.getLine(1).getText());
    assertFalse(buffer.getLine(1).isWrapped());
    session.assertCursorPosition(6, 2);
    session.process("!");
    assertTrue(buffer.getLine(1).isWrapped());
    session.assertCursorPosition(2, 3);
  }

  public void testRepeatUsesDecodedGraphicAfterSingleShift() throws IOException {
    TestSession session = new TestSession(10, 2);
    // SS2 selects DEC graphics for one character, then ASCII for one under DEC graphics.
    session.process("\033*0\033Nq\033[2b\033(0\033*B\033Nq\033[2bq");
    assertEquals("\u2500qqq\u2500", session.getTerminalTextBuffer().getLine(0).getText());
  }

  public void testRepeatScrollsAtBottomMargin() throws IOException {
    TestSession session = new TestSession(5, 2);
    session.process("abc\033[9b!");
    TerminalTextBuffer buffer = session.getTerminalTextBuffer();
    assertEquals(1, buffer.getHistoryLinesCount());
    assertEquals("abccc", buffer.getLine(-1).getText());
    assertEquals("ccccc", buffer.getLine(0).getText());
    assertTrue(buffer.getLine(0).isWrapped());
    assertEquals("cc!", buffer.getLine(1).getText());
    session.assertCursorPosition(4, 2);
  }

  public void testRepeatAcrossStreamRefills() throws IOException {
    TestSession session = new TestSession(5, 4);
    String input = "abcdx\033[10by";
    ArrayTerminalDataStream stream = new ArrayTerminalDataStream(new char[1], 0, 0) {
      private int index;

      @Override
      public char getChar() throws IOException {
        if (isEmpty() && index < input.length()) pushChar(input.charAt(index++));
        return super.getChar();
      }
    };
    JediEmulator emulator = new JediEmulator(stream, session.getTerminal());
    while (emulator.hasNext()) emulator.next();
    assertEquals("abcdx\nxxxxx\nxxxxx\ny", session.getTerminalTextBuffer().getScreenLines().trim());
    session.assertCursorPosition(2, 4);
  }

  public void testSetCursorPosition() throws IOException {
    doTest(3, 4, "X00\n" +  //X wins
            "0X \n" +
            "X X\n" +
            "   \n");
  }

  //public void testTooLargeScrollRegion() throws IOException { TODO: this test fails on Travis somehow
  //  doTest(80, 24);
  //}

  public void testMidnightCommanderOnVT100() throws IOException {
    doTest();
  }

  public void testMidnightCommanderOnXTerm() throws IOException {
    TerminalTextBuffer terminalTextBuffer = doTest();

    assertColor(terminalTextBuffer.getStyleAt(8, 2), ColorPalette.getIndexedTerminalColor(3), ColorPalette.getIndexedTerminalColor(4));
    assertColor(terminalTextBuffer.getStyleAt(23, 4), ColorPalette.getIndexedTerminalColor(7), ColorPalette.getIndexedTerminalColor(4));
    assertColor(terminalTextBuffer.getStyleAt(2, 0), ColorPalette.getIndexedTerminalColor(0), ColorPalette.getIndexedTerminalColor(6));
  }

  public void testEraseBeyondTerminalWidth() throws IOException {
    doTest();
  }

  public void testSystemCommands() throws IOException {
    doTest(30, 3);
  }

  public void testOscSetTitle() throws IOException {
    TestSession session = new TestSession(30, 3);
    session.process("\u001B]0;Title A\u001B\\Done1 ");
    Assert.assertEquals("Title A", session.getDisplay().getWindowTitle());
    session.process("\u001B]1;Title B\u001B\\Done2 ");
    Assert.assertEquals("Title B", session.getDisplay().getWindowTitle());
    session.process("\u001B]2;Title C\u001B\\Done3");
    Assert.assertEquals("Title C", session.getDisplay().getWindowTitle());
    Assert.assertEquals("Done1 Done2 Done3", session.getTerminal().getTextBuffer().getScreenLines().trim());
  }

  public void testOsc10Query() throws IOException {
    TestSession session = new TestSession(10, 10);
    session.getDisplay().setWindowForeground(new Color(16, 15, 14));
    session.process("\u001B]10;?\7");
    Assert.assertEquals("\033]10;rgb:1010/0f0f/0e0e\7", session.getTerminal().getOutputAndClear());

    session.process("\u001B]10;?\u001B\\");
    Assert.assertEquals("\033]10;rgb:1010/0f0f/0e0e\u001B\\", session.getTerminal().getOutputAndClear());
  }

  public void testOsc11Query() throws IOException {
    TestSession session = new TestSession(10, 10);
    session.getDisplay().setWindowBackground(new Color(16, 15, 14));
    session.process("\u001B]11;?\7");
    Assert.assertEquals("\033]11;rgb:1010/0f0f/0e0e\7", session.getTerminal().getOutputAndClear());

    session.process("\u001B]11;?\u001B\\");
    Assert.assertEquals("\033]11;rgb:1010/0f0f/0e0e\u001B\\", session.getTerminal().getOutputAndClear());
  }

  public void testResetToInitialState() throws IOException {
    TestSession session = new TestSession(20, 4);
    for (int i = 1; i <= 9; i++) {
      if (i > 1) {
        session.process("\r\n");
      }
      session.process("foo " + i);
    }

    assertScreenLines(session, List.of("foo 6", "foo 7", "foo 8", "foo 9"));
    assertHistoryLines(session, List.of("foo 1", "foo 2", "foo 3", "foo 4", "foo 5"));

    session.process(esc("c"));

    assertScreenLines(session, List.of(""));
    assertHistoryLines(session, List.of());
  }

  public void testSoftReset() throws IOException {
    TestSession session = new TestSession(20, 4);
    for (int i = 1; i <= 9; i++) {
      if (i > 1) {
        session.process("\r\n");
      }
      session.process("foo " + i);
    }

    assertScreenLines(session, List.of("foo 6", "foo 7", "foo 8", "foo 9"));
    assertHistoryLines(session, List.of("foo 1", "foo 2", "foo 3", "foo 4", "foo 5"));

    session.process(csi("2;3r"));
    assertEquals(2, session.getTerminal().getScrollRegionTop());

    session.process(csi("!p"));

    // DECSTR (Soft Terminal Reset) must not clear the screen or move the cursor.
    assertScreenLines(session, List.of("foo 6", "foo 7", "foo 8", "foo 9"));
    assertHistoryLines(session, List.of("foo 1", "foo 2", "foo 3", "foo 4", "foo 5"));

    assertEquals(1, session.getTerminal().getScrollRegionTop());
  }

  public void testEraseInDisplay3() throws IOException {
    TestSession session = new TestSession(20, 2);
    for (int i = 1; i <= 5; i++) {
      if (i > 1) {
        session.process("\r\n");
      }
      session.process("foo " + i);
    }

    assertScreenLines(session, List.of("foo 4", "foo 5"));
    assertHistoryLines(session, List.of("foo 1", "foo 2", "foo 3"));

    session.process(csi("3J"));

    assertScreenLines(session, List.of("", ""));
    assertHistoryLines(session, List.of());
  }

  public void testSplitSurrogatePair() throws IOException {
    TestSession session = new TestSession(6, 3);
    // \uD83D (high surrogate) + \uDE00 (low surrogate) = 😀
    session.process("Hello\uD83D\uDE00\b, World!");
    // Hello<high surrogate>
    // , Worl
    // d!
    assertScreenLines(session, List.of(
      "Hello\uD83D",
      ", Worl",
      "d!"
    ));
  }

  public void testClear() throws IOException {
    TestSession session = new TestSession(10, 5);
    session.process(String.join("", List.of(
      // position the cursor at the bottom of the screen
      "\u001b[" + session.getTerminalTextBuffer().getHeight() + ";1H",

      "foo\r\nbar\r\nbaz",

      // move the cursor up
      "\u001b[A",

      // move the cursor to the beginning of the line
      "\r",

      // clear the screen from the cursor position to the end of the screen
      "\u001b[0J"
    )));
    assertScreenLines(session, List.of(
      "",
      "",
      "foo",
      "",
      ""
    ));
  }

  public void testCsiWithSpaceIntermediate() throws IOException {
    TestSession session = new TestSession(10, 2);
    session.process(String.join("", List.of(
      "0123456789",
      "\u001b[D" /* move the cursor left */,
      "\u001b[6 q" /* set the cursor shape to steady bar */
    )));
    assertScreenLines(session, List.of(
      "0123456789"
    ));
    assertEquals(CursorShape.STEADY_VERTICAL_BAR, session.getDisplay().getCursorShape());
    assertEquals(new CellPosition(10, 1), session.getTerminal().getCursorPosition());
  }

  public void testCharactersFromUnsupportedCsiAreNotPrinted() throws IOException {
    TestSession session = new TestSession(20, 2);
    session.process(String.join("", List.of(
      "foo",
      "\u001b[=5u", // https://sw.kovidgoyal.net/kitty/keyboard-protocol/#progressive-enhancement
      " bar",
      "\u001b[=0u",
      " baz",
      "\u001b[<u"  // https://sw.kovidgoyal.net/kitty/keyboard-protocol/#quickstart
    )));
    assertScreenLines(session, List.of(
      "foo bar baz"
    ));
  }

  public void testCursorIsLockedInsideScreen1() throws IOException {
    TestSession session = new TestSession(80, 24);
    session.process(csi("1;1H"));
    session.process("foo");
    session.process("\b\b\b\b");
    session.process("bar");
    assertScreenLines(session, List.of("bar"));
  }

  public void testCursorIsLockedInsideScreen2() throws IOException {
    TestSession session = new TestSession(80, 24);
    session.process("\r" + csi("2d") + "Ready");
    session.process("\r" + csi("1d") + "Steady");
    session.process("\r" + csi("0d") + "Go");
    assertScreenLines(session, List.of("Goeady", "Ready"));
  }

  public void testDeviceStatusReportWithOriginMode() throws IOException {
    TestSession session = new TestSession(80, 24);
    // Set scrolling region to lines 2-23 (leaving 1 line at top and bottom).
    session.process("\u001B[2;23r");
    // Set Origin Mode (DECOM).
    session.process("\u001B[?6h");
    // Move cursor to 1,1 (relative to scrolling region, so absolute 2,1).
    session.process("\u001B[1;1H");
    assertEquals(2,session.getTerminal().getCursorY());
    // Request Cursor Position (DSR).
    session.process("\u001B[6n");
    String response = session.getTerminal().getOutputAndClear();
    assertEquals("\u001B[1;1R", response);
  }

  public void testNoScrollWhenOutsideScrollRegion() throws IOException {
    TestSession session = new TestSession(80, 5);
    // Set scrolling region to lines 1-3.
    session.process("\u001B[1;3r");
    // Fill lines 1-3.
    session.process("Line 1\r\nLine 2\r\nLine 3");
    // Move to line 4 (outside region).
    session.process("\u001B[4;1H");
    session.process("Line 4");
    // Newline at line 4 should move to line 5 and NOT scroll region 1-3.
    session.process("\r\n");
    session.process("Line 5");
    assertScreenLines(session,List.of(
      "Line 1",
      "Line 2",
      "Line 3",
      "Line 4",
      "Line 5"
    ));
    // Further lines replace the last line.
    session.process("\r\n");
    session.process("Line 6");
    assertScreenLines(session,List.of(
      "Line 1",
      "Line 2",
      "Line 3",
      "Line 4",
      "Line 6"
    ));
  }

  private void assertScreenLines(@NotNull TestSession session, @NotNull List<String> expectedScreenLines) {
    Assert.assertEquals(expectedScreenLines, TerminalLinesUtilKt.getLineTexts(session.getTerminalTextBuffer().getScreenLinesStorage()));
  }

  private void assertHistoryLines(@NotNull TestSession session, @NotNull List<String> expectedHistoryLines) {
    Assert.assertEquals(expectedHistoryLines, TerminalLinesUtilKt.getLineTexts(session.getTerminalTextBuffer().getHistoryLinesStorage()));
  }

  @SuppressWarnings("SameParameterValue")
  private static @NotNull String esc(@NotNull String string) {
    return "\u001B" + string;
  }

  @SuppressWarnings("SameParameterValue")
  private static @NotNull String csi(@NotNull String string) {
    return "\u001B[" + string;
  }

  @Override
  protected @NotNull Path getPathToTest() {
    return TestPathsManager.getTestDataPath().resolve(getName());
  }
}
