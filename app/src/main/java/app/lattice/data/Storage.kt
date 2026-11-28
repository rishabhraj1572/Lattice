package app.lattice.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.*
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString

private val Context.dataStore by preferencesDataStore("lattice")
class CredentialVault {
    private val alias = "lattice.profiles.v1"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias,null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key()) }
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)),Base64.NO_WRAP)
    }
    fun decrypt(encoded: String): String {
        val bytes = Base64.decode(encoded,Base64.NO_WRAP)
        require(bytes.size > 28)
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes.copyOfRange(0,12)))
            String(doFinal(bytes.copyOfRange(12,bytes.size)),Charsets.UTF_8)
        }
    }
}
class Settings internal constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context): this(context.dataStore)
    private val vault = CredentialVault()
    suspend fun profiles(): List<ServerProfile> {
        val encrypted = store.data.first()[stringPreferencesKey("profiles")] ?: return emptyList()
        return wireJson.decodeFromString(vault.decrypt(encrypted))
    }
    suspend fun saveProfiles(profiles: List<ServerProfile>) {
        require(profiles.none { ConnectionInput.pairing(it.url,it.allowLocalHttp) != null }) { "Pairing links must be redeemed before saving." }
        val encrypted = vault.encrypt(wireJson.encodeToString(profiles))
        store.edit { it[stringPreferencesKey("profiles")] = encrypted }
    }
    suspend fun upsertProfile(profile: ServerProfile): List<ServerProfile> {
        ConnectionInput.validate(profile)
        require(ConnectionInput.pairing(profile.url,profile.allowLocalHttp) == null) { "Pairing links must be redeemed before saving." }
        var result = emptyList<ServerProfile>()
        store.edit { preferences ->
            val key = stringPreferencesKey("profiles")
            val existing = preferences[key]?.let { wireJson.decodeFromString<List<ServerProfile>>(vault.decrypt(it)) }.orEmpty()
            result = existing.filterNot { it.id == profile.id } + profile
            preferences[key] = vault.encrypt(wireJson.encodeToString(result))
        }
        return result
    }
    suspend fun removeProfile(id: String): List<ServerProfile> {
        var result = emptyList<ServerProfile>()
        store.edit { preferences ->
            val key = stringPreferencesKey("profiles")
            val existing = preferences[key]?.let { wireJson.decodeFromString<List<ServerProfile>>(vault.decrypt(it)) }.orEmpty()
            result = existing.filterNot { it.id == id }
            preferences[key] = vault.encrypt(wireJson.encodeToString(result))
        }
        return result
    }
    suspend fun string(key: String,default: String = "") = store.data.first()[stringPreferencesKey(key)] ?: default
    suspend fun put(key: String,value: String) { store.edit { it[stringPreferencesKey(key)] = value } }
    suspend fun writeDraft(key: String,value: String) {
        store.edit { p ->
            // A send/navigation write may resume after local content storage was disabled and cleared.
            // Check the durable preference in this same transaction, not at the call site before suspension.
            val draftKey = stringPreferencesKey(key)
            if(p[stringPreferencesKey("cache")] == "false") p.remove(draftKey) else p[draftKey] = value
        }
    }
    suspend fun deliveries(scope: String): List<DeliveryRecord> = string("deliveries.$scope").takeIf { it.isNotBlank() }
        ?.let { wireJson.decodeFromString(it) } ?: emptyList()
    suspend fun delivery(scope: String,record: DeliveryRecord) {
        store.edit { p ->
            val key = stringPreferencesKey("deliveries.$scope")
            val rows = p[key]?.let { wireJson.decodeFromString<List<DeliveryRecord>>(it) }.orEmpty()
            val durable = if(record.temporary || p[stringPreferencesKey("cache")] == "false") record.copy(text = "",files = emptyList()) else record
            p[key] = wireJson.encodeToString(rows.filterNot { it.token == record.token } + durable)
            // The commit marker and removal of draft intent share one durable transaction.
            if(record.replacementState == "committed") p.remove(stringPreferencesKey("replacement.$scope.${record.sessionId}"))
        }
    }
    suspend fun settleDelivery(scope: String,token: String) {
        store.edit { p ->
            val key = stringPreferencesKey("deliveries.$scope")
            val rows = p[key]?.let { wireJson.decodeFromString<List<DeliveryRecord>>(it) }.orEmpty()
            p[key] = wireJson.encodeToString(rows.filterNot { it.token == token })
        }
    }
    suspend fun clearDrafts() { store.edit { p -> p.asMap().keys.filter { it.name.startsWith("draft.") }.forEach { p.remove(it) } } }
    suspend fun clearDeliveryText() { store.edit { p ->
        p.asMap().keys.filter { it.name.startsWith("deliveries.") }.forEach { raw ->
            val key = stringPreferencesKey(raw.name)
            p[key]?.let { text -> p[key] = wireJson.encodeToString(wireJson.decodeFromString<List<DeliveryRecord>>(text).map { it.copy(text = "",files = emptyList()) }) }
        }
    } }
    suspend fun updateTemporary(scope: String,add: Set<String> = emptySet(),remove: Set<String> = emptySet()) {
        store.edit { p ->
            val key = stringPreferencesKey("temporary.$scope")
            val ids = p[key].orEmpty().split('|').filter(String::isNotBlank).toSet()
            p[key] = ((ids + add) - remove).joinToString("|")
        }
    }
}

@Entity(tableName = "sessions",primaryKeys = ["scope","id"])
data class SessionEntity(val scope: String,val id: String,val updated: Long,val payload: String)
@Entity(tableName = "messages",primaryKeys = ["scope","sessionId","id"],indices = [Index(value = ["scope","sessionId"])])
data class MessageEntity(val scope: String,val sessionId: String,val id: String,val created: Long,val payload: String)
@Dao interface CacheDao {
    @Query("SELECT * FROM sessions WHERE scope = :scope ORDER BY updated DESC") suspend fun sessions(scope: String): List<SessionEntity>
    @Query("SELECT * FROM messages WHERE scope = :scope AND sessionId = :id ORDER BY created ASC, id ASC") suspend fun messages(scope: String,id: String): List<MessageEntity>
    @Upsert suspend fun upsertSessions(rows: List<SessionEntity>)
    @Upsert suspend fun upsertMessages(rows: List<MessageEntity>)
    @Query("DELETE FROM sessions WHERE scope = :scope") suspend fun clearSessions(scope: String)
    @Query("DELETE FROM messages WHERE scope = :scope AND sessionId = :id") suspend fun clearMessages(scope: String,id: String)
    @Query("DELETE FROM sessions") suspend fun clearAllSessions()
    @Query("DELETE FROM messages") suspend fun clearAllMessages()
}
@Database(entities = [SessionEntity::class,MessageEntity::class],version = 1,exportSchema = true)
abstract class LatticeDatabase: RoomDatabase() { abstract fun cache(): CacheDao }
class LocalCache(private val db: LatticeDatabase,private val canStore: suspend () -> Boolean) {
    private val writes = Mutex()
    companion object {
        fun scope(p: ServerProfile) = MessageDigest.getInstance("SHA-256").digest("${p.id}|${p.url.trimEnd('/')}|${p.directory}".toByteArray()).joinToString("") { "%02x".format(it) }
    }
    suspend fun sessions(scope: String) = db.cache().sessions(scope).map { wireJson.decodeFromString<ChatSession>(it.payload) }
    suspend fun messages(scope: String,id: String) = db.cache().messages(scope,id).map { wireJson.decodeFromString<ChatMessage>(it.payload) }.filterNot { it.isConfiguration }
    suspend fun sessions(scope: String,rows: List<ChatSession>) = writes.withLock {
        // HTTP responses may outlive disable-and-clear. Guard the final write, not its old request state.
        if(!canStore()) return@withLock
        db.withTransaction {
            db.cache().clearSessions(scope)
            db.cache().upsertSessions(rows.filterNot { it.temporary }.map { SessionEntity(scope,it.id,it.updated,wireJson.encodeToString(it)) })
        }
    }
    suspend fun messages(scope: String,id: String,rows: List<ChatMessage>) = writes.withLock {
        if(!canStore()) return@withLock
        db.withTransaction {
            db.cache().clearMessages(scope,id)
            // Local pending rows belong to the recovery ledger, not authoritative history.
            db.cache().upsertMessages(rows.filter { it.delivery.isBlank() && !it.isConfiguration }.map { MessageEntity(scope,id,it.id,it.time,wireJson.encodeToString(it)) })
        }
    }
    suspend fun clear() = writes.withLock {
        // A write admitted before disable completes first; a late one must recheck the durable preference.
        db.withTransaction { db.cache().clearAllMessages(); db.cache().clearAllSessions() }
    }
}
