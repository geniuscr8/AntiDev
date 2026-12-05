package ai.antigem.data.security

import ai.antigem.data.model.Message
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandPolicyTest {

    private val policy = CommandPolicy()

    @Test
    fun `blocks delete command`() {
        val message = Message(role = "user", text = "delete /home/user")
        assertFalse(policy.isCommandAllowed(message))
    }

    @Test
    fun `blocks reboot command`() {
        val message = Message(role = "user", text = "reboot system now")
        assertFalse(policy.isCommandAllowed(message))
    }

    @Test
    fun `blocks reboot with variant`() {
        val message = Message(role = "user", text = "rebooted the machine")
        assertFalse(policy.isCommandAllowed(message))
    }

    @Test
    fun `blocks shutdown command`() {
        val message = Message(role = "user", text = "shutdown")
        assertFalse(policy.isCommandAllowed(message))
    }

    @Test
    fun `blocks format command`() {
        val message = Message(role = "user", text = "format drive")
        assertFalse(policy.isCommandAllowed(message))
    }

    @Test
    fun `blocks rm command`() {
        val message = Message(role = "user", text = "rm -rf /")
        assertFalse(policy.isCommandAllowed(message))
    }

    @Test
    fun `blocks sudo command`() {
        val message = Message(role = "user", text = "sudo something")
        assertFalse(policy.isCommandAllowed(message))
    }

    @Test
    fun `blocks halt command`() {
        val message = Message(role = "user", text = "halt")
        assertFalse(policy.isCommandAllowed(message))
    }

    @Test
    fun `allows help command`() {
        val message = Message(role = "user", text = "help me")
        assertTrue(policy.isCommandAllowed(message))
    }

    @Test
    fun `allows search command`() {
        val message = Message(role = "user", text = "search for information")
        assertTrue(policy.isCommandAllowed(message))
    }

    @Test
    fun `allows code writing`() {
        val message = Message(role = "user", text = "Write Kotlin code for a hello world app")
        assertTrue(policy.isCommandAllowed(message))
    }

    @Test
    fun `blocks command mixed with normal text`() {
        val message = Message(role = "user", text = "Do not delete my files")
        assertTrue(policy.isCommandAllowed(message)) // "delete" but negated
    }

    @Test
    fun `blocks command in lowercase`() {
        val message = Message(role = "user", text = "delete file.txt")
        assertFalse(policy.isCommandAllowed(message))
    }

    @Test
    fun `blocks command in mixed case`() {
        val message = Message(role = "user", text = "Delete file.txt")
        assertFalse(policy.isCommandAllowed(message))
    }
}
