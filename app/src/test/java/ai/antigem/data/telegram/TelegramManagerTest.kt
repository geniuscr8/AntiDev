package ai.antigem.data.telegram

import org.junit.Assert.assertEquals
import org.junit.Test

/** The paired-chat command split: exact commands only, with Telegram's @BotName suffix tolerated. */
class TelegramManagerTest {

    @Test
    fun promptWithText() {
        assertEquals("/prompt" to "hello world", TelegramManager.parseCommand("/prompt hello world"))
    }

    @Test
    fun promptWithBotSuffixInGroup() {
        assertEquals("/prompt" to "hello", TelegramManager.parseCommand("/prompt@AntiDevBot hello"))
    }

    @Test
    fun bareCommand() {
        assertEquals("/approve" to "", TelegramManager.parseCommand("/approve"))
        assertEquals("/deny" to "", TelegramManager.parseCommand("/deny"))
    }

    @Test
    fun lookalikeIsNotPrompt() {
        assertEquals("/promptfoo" to "bar", TelegramManager.parseCommand("/promptfoo bar"))
    }

    @Test
    fun plainTextHasNoCommand() {
        assertEquals("" to "hello", TelegramManager.parseCommand("hello"))
    }

    @Test
    fun pairingStartWithCode() {
        assertEquals("/start" to "123456", TelegramManager.parseCommand("/start 123456"))
        assertEquals("/start" to "123456", TelegramManager.parseCommand("/start@AntiDevBot 123456"))
    }

    @Test
    fun commandIsCaseInsensitiveAndKeepsMultilinePrompt() {
        assertEquals("/prompt" to "line1\nline2", TelegramManager.parseCommand("/PROMPT\nline1\nline2"))
    }
}
