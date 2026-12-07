package com.jediterm.terminal.emulator.mouse

import com.jediterm.terminal.ArrayTerminalDataStream
import com.jediterm.terminal.emulator.JediEmulator
import com.jediterm.terminal.model.StyleState
import com.jediterm.terminal.model.TerminalTextBuffer
import com.jediterm.util.BackBufferTerminal
import org.junit.Assert.assertEquals
import org.junit.Test

class MouseModeResetTest {

  private class RecordingTerminal : BackBufferTerminal(TerminalTextBuffer(80, 24, StyleState()), StyleState()) {
    var currentMouseMode: MouseMode = MouseMode.MOUSE_REPORTING_NONE
      private set
    var currentMouseFormat: MouseFormat = MouseFormat.MOUSE_FORMAT_XTERM
      private set

    override fun setMouseMode(mode: MouseMode) {
      currentMouseMode = mode
      super.setMouseMode(mode)
    }

    override fun setMouseFormat(mouseFormat: MouseFormat) {
      currentMouseFormat = mouseFormat
      super.setMouseFormat(mouseFormat)
    }
  }

  private fun process(terminal: RecordingTerminal, input: String) {
    val emulator = JediEmulator(ArrayTerminalDataStream(input.toCharArray()), terminal)
    while (emulator.hasNext()) {
      emulator.next()
    }
  }

  @Test
  fun `disabling inactive mouse modes does not clear active normal reporting`() {
    val terminal = RecordingTerminal()
    process(terminal, "\u001b[?1000h\u001b[?1002l\u001b[?1003l")
    assertEquals(MouseMode.MOUSE_REPORTING_NORMAL, terminal.currentMouseMode)
  }

  @Test
  fun `disabling active mouse mode resets to none`() {
    val kept = RecordingTerminal()
    process(kept, "\u001b[?1002h\u001b[?1000l\u001b[?1003l")
    assertEquals(MouseMode.MOUSE_REPORTING_BUTTON_MOTION, kept.currentMouseMode)

    val cleared = RecordingTerminal()
    process(cleared, "\u001b[?1002h\u001b[?1000l\u001b[?1002l")
    assertEquals(MouseMode.MOUSE_REPORTING_NONE, cleared.currentMouseMode)
  }

  @Test
  fun `disabling inactive mouse formats does not clear active SGR format`() {
    val kept = RecordingTerminal()
    process(kept, "\u001b[?1006h\u001b[?1005l\u001b[?1015l")
    assertEquals(MouseFormat.MOUSE_FORMAT_SGR, kept.currentMouseFormat)

    val cleared = RecordingTerminal()
    process(cleared, "\u001b[?1006h\u001b[?1005l\u001b[?1006l")
    assertEquals(MouseFormat.MOUSE_FORMAT_XTERM, cleared.currentMouseFormat)
  }

  @Test
  fun `terminal resets clear tracked mouse mode and format`() {
    val softReset = RecordingTerminal()
    process(softReset, "\u001b[?1000h\u001b[?1006h\u001b[!p\u001b[?1002h\u001b[?1000l")
    assertEquals(MouseMode.MOUSE_REPORTING_BUTTON_MOTION, softReset.currentMouseMode)
    assertEquals(MouseFormat.MOUSE_FORMAT_XTERM, softReset.currentMouseFormat)

    val hardReset = RecordingTerminal()
    process(hardReset, "\u001b[?1003h\u001b[?1006h\u001bc\u001b[?1000h\u001b[?1003l")
    assertEquals(MouseMode.MOUSE_REPORTING_NORMAL, hardReset.currentMouseMode)
    assertEquals(MouseFormat.MOUSE_FORMAT_XTERM, hardReset.currentMouseFormat)
  }
}
