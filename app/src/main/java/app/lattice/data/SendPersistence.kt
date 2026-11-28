package app.lattice.data

/** Narrow persistence boundary for deterministic send/recovery fault tests; no runtime fault flags. */
internal interface SendPersistence {
    suspend fun writeDraft(key: String,value: String)
    suspend fun delivery(scope: String,record: DeliveryRecord)
    suspend fun settleDelivery(scope: String,token: String)
}

internal class SettingsSendPersistence(private val settings: Settings): SendPersistence {
    override suspend fun writeDraft(key: String,value: String) = settings.writeDraft(key,value)
    override suspend fun delivery(scope: String,record: DeliveryRecord) = settings.delivery(scope,record)
    override suspend fun settleDelivery(scope: String,token: String) = settings.settleDelivery(scope,token)
}
