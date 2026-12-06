package ai.antigem.data.security

import ai.antigem.data.model.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretGuardTest {

    private val guard = SecretGuard()

    // ---- ordinary keyword assignments still detected (previous behaviour) ----

    @Test
    fun `detects password in single quotes`() {
        assertTrue(guard.hasSecrets(Message(role = "user", text = "My password is 'secret123'")))
    }

    @Test
    fun `detects password in double quotes`() {
        assertTrue(guard.hasSecrets(Message(role = "user", text = "Password \"secret123\"")))
    }

    @Test
    fun `detects password without quotes`() {
        assertTrue(guard.hasSecrets(Message(role = "user", text = "My password: secret123")))
    }

    @Test
    fun `detects secret keyword`() {
        assertTrue(guard.hasSecrets(Message(role = "user", text = "My secret key is abc123")))
    }

    @Test
    fun `detects apikey keyword`() {
        assertTrue(guard.hasSecrets(Message(role = "user", text = "apikey=xyz789")))
    }

    @Test
    fun `detects openai format api keys`() {
        assertTrue(guard.hasSecrets(Message(role = "user", text = "Key: sk-proj-1234567890abcdef1234567890abcdef1234567890")))
    }

    @Test
    fun `no secrets when text is clean`() {
        assertFalse(guard.hasSecrets(Message(role = "user", text = "Can you help me write code?")))
    }

    @Test
    fun `empty message has no secrets`() {
        assertFalse(guard.hasSecrets(Message(role = "user", text = "")))
    }

    // ---- plan patterns ----

    @Test
    fun `detects anthropic keys`() {
        val key = "sk-ant-" + "a1B2".repeat(8)
        assertTrue(guard.hasSecrets("anthropic key $key"))
    }

    @Test
    fun `detects google api keys`() {
        assertTrue(guard.hasSecrets("key AIza" + "1".repeat(35)))
    }

    @Test
    fun `detects github tokens`() {
        assertTrue(guard.hasSecrets("ghp_" + "a".repeat(36)))
        assertTrue(guard.hasSecrets("github_pat_" + "A".repeat(30)))
    }

    @Test
    fun `detects aws access keys`() {
        assertTrue(guard.hasSecrets("AKIA1234567890ABCDEF"))
    }

    @Test
    fun `detects slack tokens`() {
        assertTrue(guard.hasSecrets("xoxb-1234567890-abcdEFGH"))
    }

    @Test
    fun `detects bearer tokens`() {
        assertTrue(guard.hasSecrets("Authorization: Bearer abcdefgh12345678"))
    }

    @Test
    fun `detects private key headers`() {
        assertTrue(guard.hasSecrets("-----BEGIN OPENSSH PRIVATE KEY-----"))
    }

    // ---- placeholders are not secrets ----

    @Test
    fun `placeholders do not trigger`() {
        assertFalse(guard.hasSecrets("api_key=sk-test"))
        assertFalse(guard.hasSecrets("api_key=<your-token-here>"))
        assertFalse(guard.hasSecrets("token is \${MY_TOKEN}"))
        assertFalse(guard.hasSecrets("password is YOUR_PASSWORD"))
        assertFalse(guard.hasSecrets("api_key=xxxxxxxxxxxxxxxxxxxx"))
    }

    // ---- modes and redaction ----

    @Test
    fun `default mode blocks, provider mode is honoured`() {
        assertEquals(SecretGuard.Mode.BLOCK, SecretGuard().mode())
        assertEquals(SecretGuard.Mode.WARN, SecretGuard { SecretGuard.Mode.WARN }.mode())
        assertEquals(SecretGuard.Mode.OFF, SecretGuard { SecretGuard.Mode.OFF }.mode())
    }

    @Test
    fun `redact replaces the secret value and keeps the rest`() {
        val text = "deploy with api_key=abc12345xyz please"
        val redacted = guard.redact(text)
        assertTrue(redacted.contains("[REDACTED:"))
        assertFalse(redacted.contains("abc12345xyz"))
        assertTrue(redacted.startsWith("deploy with api_key="))
        assertTrue(redacted.endsWith(" please"))
        // The redacted marker itself must not re-trigger detection.
        assertFalse(guard.hasSecrets(redacted))
    }

    @Test
    fun `scan reports kinds and spans`() {
        val findings = guard.scan("Bearer abcdefgh12345678")
        assertEquals(1, findings.size)
        assertEquals("bearer-token", findings[0].kind)
        assertEquals("abcdefgh12345678", findings[0].value)
    }
}
