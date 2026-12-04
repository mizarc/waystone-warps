package dev.mizarc.waystonewarps.infrastructure.persistence.groups

import IconMeta
import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import dev.mizarc.waystonewarps.domain.warps.WarpGroupRepository
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class WarpGroupRepositorySQLite(private val storage: Storage) : WarpGroupRepository {
    private val t = storage.connection.tables
    private val groups: MutableMap<UUID, WarpGroup> = ConcurrentHashMap()
    private val iconMetaJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    init {
        preload()
    }

    override fun getAll(): List<WarpGroup> = groups.values.toList()

    override fun getById(id: UUID): WarpGroup? = groups[id]

    override fun getByName(name: String): WarpGroup? =
        groups.values.firstOrNull { it.name.equals(name, ignoreCase = true) }

    override fun add(group: WarpGroup) {
        storage.writer.write("add group ${group.id}",
            "INSERT INTO ${t.warpGroups} (id, name, createdBy, icon, iconMeta) VALUES (?, ?, ?, ?, ?);",
            listOf(group.id, group.name, group.createdBy, group.icon, iconMetaJson.encodeToString(group.iconMeta))
        ) { groups[group.id] = group }
    }

    override fun update(group: WarpGroup) {
        storage.writer.write("update group ${group.id}",
            "UPDATE ${t.warpGroups} SET name=?, createdBy=?, icon=?, iconMeta=? WHERE id=?",
            listOf(group.name, group.createdBy, group.icon, iconMetaJson.encodeToString(group.iconMeta), group.id)
        ) { groups[group.id] = group }
    }

    override fun remove(id: UUID) {
        storage.writer.write("remove group $id", "DELETE FROM ${t.warpGroups} WHERE id=?", listOf(id)) {
            groups.remove(id)
        }
    }

    private fun preload() {
        val results = storage.connection.getResults("SELECT * FROM ${t.warpGroups};")
        for (result in results) {
            val group = WarpGroup(
                UUID.fromString(result.getString("id")),
                UUID.fromString(result.getString("createdBy")),
                result.getString("name"),
                result.getString("icon"),
                runCatching {
                    val raw = result.getString("iconMeta")
                    if (raw.isNullOrBlank()) IconMeta() else iconMetaJson.decodeFromString<IconMeta>(raw)
                }.getOrDefault(IconMeta())
            )
            groups[group.id] = group
        }
    }
}
