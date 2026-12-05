package ai.antigem.data.security

import ai.antigem.data.model.Message
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretGuardTest {

    private val guard = SecretGuard()

    @Test
    fun `detects password in single quotes`() {
        val message = Message(role = "user", text = "My password is 'secret123'")
        assertTrue(guard.hasSecrets(message))
    }

    @Test
    fun `detects password in double quotes`() {
        val message = Message(role = "user", text = "Password \"secret123\"")
        assertTrue(guard.hasSecrets(message))
    }

    @Test
    fun `detects password without quotes`() {
        val message = Message(role = "user", text = "My password: secret123")
        assertTrue(guard.hasSecrets(message))
    }

    @Test
    fun `detects secret keyword`() {
        val message = Message(role = "user", text = "My secret key is abc123")
        assertTrue(guard.hasSecrets(message))
    }

    @Test
    fun `detects apikey keyword`() {
        val message = Message(role = "user", text = "apikey=xyz789")
        assertTrue(guard.hasSecrets(message))
    }

    @Test
    fun `detects openai format api keys`() {
        val message = Message(role = "user", text = "Key: sk-proj-1234567890abcdef1234567890abcdef1234567890")
        assertTrue(guard.hasSecrets(message))
    }

    @Test
    fun `no secrets when text is clean`() {
        val message = Message(role = "user", text = "Can you help me write code?")
        assertFalse(guard.hasSecrets(message))
    }

    @Test
    fun `empty message has no secrets`() {
        val message = Message(role = "user", text = "")
        assertFalse(guard.hasSecrets(message))
    }

    @Test
    fun `detects multiple secrets in same message`() {
        val message = Message(
            role = "user",
            text = "Use password='pwd123' and apikey=xyz789"
        )
        assertTrue(guard.hasSecrets(message))
    }
}
