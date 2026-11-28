package app.lattice.data

import java.security.SecureRandom

/** OpenCode's ascending ID layout: low 48 timestamp/counter bits plus 14 base62 characters.
 * Keep the ID stable in the delivery ledger before POST; never generate a replacement on retry.
 */
object MessageIds {
    private val generator = MessageIdGenerator()
    fun next(): String = generator.next()
}

internal class MessageIdGenerator(
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom(),
) {
    private var lastTick = -1L

    @Synchronized fun next(): String {
        // The logical tick also handles clock rollback and more than 4095 IDs in a millisecond.
        val tick = maxOf(clock() * 4096 + 1,lastTick + 1)
        lastTick = tick
        val prefix = (tick and 0xffffffffffffL).toString(16).padStart(12,'0')
        val alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
        return "msg_" + prefix + buildString { repeat(14) { append(alphabet[random.nextInt(alphabet.length)]) } }
    }
}
