package app.lattice.data

/** Main-thread request ownership. An old completion can never release a newer request's guard. */
class PendingSends {
    private val owners = mutableMapOf<String,String>()
    val sessions: Set<String> get() = owners.keys.toSet()
    operator fun contains(session: String?): Boolean = session != null && owners.containsKey(session)
    fun tokenFor(session: String): String? = owners[session]
    fun claim(session: String,token: String) {
        require(session.isNotBlank() && token.isNotBlank())
        owners[session] = token
    }
    fun release(session: String,token: String): Boolean {
        if(owners[session] != token) return false
        owners.remove(session)
        return true
    }
    fun clear() = owners.clear()
}
