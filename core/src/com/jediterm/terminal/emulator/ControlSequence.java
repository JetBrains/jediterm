package com.jediterm.terminal.emulator;

import com.jediterm.core.util.Ascii;
import com.jediterm.terminal.TerminalDataStream;
import com.jediterm.terminal.util.CharUtils;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;

public class ControlSequence {
  private int myArgc;

  private int[] myArgv;

  private char myFinalChar;

  private ArrayList<Character> myUnhandledChars;

  private StringBuilder myIntermediateChars;

  private boolean myStartsWithExclamationMark = false; // true when CSI !
  private boolean myStartsWithQuestionMark = false; // true when CSI ?
  private boolean myStartsWithMoreMark = false; // true when CSI >
  private boolean myStartsWithLessMark = false; // true when CSI <
  private boolean myStartsWithEqualsMark = false; // true when CSI =

  private final StringBuilder mySequenceString = new StringBuilder();


  ControlSequence(final TerminalDataStream channel) throws IOException {
    myArgv = new int[5];
    myArgc = 0;

    readControlSequence(channel);
  }

  private void readControlSequence(final TerminalDataStream channel) throws IOException {
    myArgc = 0;
    // Read integer arguments
    int digit = 0;
    int seenDigit = 0;
    int pos = -1;

    while (true) {
      final char b = channel.getChar();
      mySequenceString.append(b);
      pos++;
      if (b == '!' && pos == 0) {
        myStartsWithExclamationMark = true;
      }
      else if (b == '?' && pos == 0) {
        myStartsWithQuestionMark = true;
      }
      else if (b == '>' && pos == 0) {
        myStartsWithMoreMark = true;
      }
      else if (b == '<' && pos == 0) {
        myStartsWithLessMark = true;
      }
      else if (b == '=' && pos == 0) {
        myStartsWithEqualsMark = true;
      }
      else if (b == ';') {
        if (digit > 0) {
          myArgc++;
          if (myArgc == myArgv.length) {
            int[] replacement = new int[myArgv.length * 2];
            System.arraycopy(myArgv, 0, replacement, 0, myArgv.length);
            myArgv = replacement;
          }
          myArgv[myArgc] = 0;
          digit = 0;
        }
      }
      else if ('0' <= b && b <= '9') {
        myArgv[myArgc] = myArgv[myArgc] * 10 + b - '0';
        digit++;
        seenDigit = 1;
      }
      else if (0x20 <= b && b <= 0x2F) {
        // Intermediate bytes - valid inside CSI but not parameters.
        addIntermediate(b);
      }
      else if (':' <= b && b <= '?') {
        addUnhandled(b);
      }
      else if (0x40 <= b && b <= 0x7E) {
        myFinalChar = b;
        break;
      }
      else {
        addUnhandled(b);
      }
    }
    myArgc += seenDigit;
  }

  private void addUnhandled(final char b) {
    if (myUnhandledChars == null) {
      myUnhandledChars = new ArrayList<>();
    }
    myUnhandledChars.add(b);
  }

  private void addIntermediate(final char b) {
    if (myIntermediateChars == null) {
      myIntermediateChars = new StringBuilder();
    }
    myIntermediateChars.append(b);
  }

  public boolean pushBackReordered(final TerminalDataStream channel) throws IOException {
    if (myUnhandledChars == null) return false;
    if (myFinalChar == 'b') {
      // A malformed REP must not turn parameter bytes into text. Preserve embedded controls.
      for (int index = myUnhandledChars.size() - 1; index >= 0; index--) {
        char ch = myUnhandledChars.get(index);
        // ESC's final byte was already consumed. Replaying it would swallow the next character.
        if (ch < ' ' && ch != Ascii.ESC) channel.pushChar(ch);
      }
      return true;
    }
    final char[] bytes = new char[1024]; // can't be more than the whole buffer...
    int i = 0;
    for (final char b : myUnhandledChars) {
      bytes[i++] = b;
    }
    bytes[i++] = (byte)Ascii.ESC;
    bytes[i++] = (byte)'[';

    if (myStartsWithExclamationMark) {
      bytes[i++] = (byte)'!';
    }
    else if (myStartsWithQuestionMark) {
      bytes[i++] = (byte)'?';
    }
    else if (myStartsWithMoreMark) {
      bytes[i++] = (byte)'>';
    }
    else if (myStartsWithLessMark) {
      bytes[i++] = (byte)'<';
    }
    else if (myStartsWithEqualsMark) {
      bytes[i++] = (byte)'=';
    }

    for (int argi = 0; argi < myArgc; argi++) {
      if (argi != 0) bytes[i++] = ';';
      String s = Integer.toString(myArgv[argi]);
      for (int j = 0; j < s.length(); j++) {
        bytes[i++] = s.charAt(j);
      }
    }
    bytes[i++] = myFinalChar;
    channel.pushBackBuffer(bytes, i);
    return true;
  }

  // Validate the original bytes since parsing into myArgv can overflow or skip empty parameters.
  int getSingleDecimalParameter(int limit) {
    int value = 0;
    for (int i = 0; i < mySequenceString.length() - 1; i++) {
      char c = mySequenceString.charAt(i);
      if (c < '0' || c > '9') return -1;
      long next = value * 10L + (c - '0');
      if (next > limit) return -1;
      value = (int)next;
    }
    return value;
  }

  int getCount() {
    return myArgc;
  }

  final int getArg(final int index, final int defaultValue) {
    if (index >= myArgc) {
      return defaultValue;
    }
    return myArgv[index];
  }

  private void appendToBuffer(final StringBuilder sb) {
    sb.append("ESC[");

    if (myStartsWithExclamationMark) {
      sb.append("!");
    }
    else if (myStartsWithQuestionMark) {
      sb.append("?");
    }
    else if (myStartsWithMoreMark) {
      sb.append(">");
    }
    else if (myStartsWithLessMark) {
      sb.append("<");
    }
    else if (myStartsWithEqualsMark) {
      sb.append("=");
    }

    String sep = "";
    for (int i = 0; i < myArgc; i++) {
      sb.append(sep);
      sb.append(myArgv[i]);
      sep = ";";
    }
    if (myIntermediateChars != null) {
      sb.append(myIntermediateChars);
    }
    sb.append(myFinalChar);

    if (myUnhandledChars != null) {
      sb.append(" Unhandled:");
      CharUtils.CharacterType last = CharUtils.CharacterType.NONE;
      for (final char b : myUnhandledChars) {
        last = CharUtils.appendChar(sb, last, b);
      }
    }
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    appendToBuffer(sb);
    return sb.toString();
  }

  public char getFinalChar() {
    return myFinalChar;
  }

  public boolean startsWithExclamationMark() {
    return myStartsWithExclamationMark;
  }

  public boolean startsWithQuestionMark() {
    return myStartsWithQuestionMark;
  }

  public boolean startsWithMoreMark() {
    return myStartsWithMoreMark;
  }

  public @NotNull String getDebugInfo() {
    StringBuilder sb = new StringBuilder();
    sb.append("parsed: ");
    appendToBuffer(sb);
    sb.append(", raw: ESC[");
    sb.append(mySequenceString);
    return sb.toString();
  }
}