package dev.mizarc.waystonewarps.infrastructure.persistence.migrations

/**
 * Every SQLite migration, in order. When you add MigrationN here, also add its MySQL twin to
 * `MySqlMigrations` (storage package); `MySqlSchemaTest` fails until both reach the same version.
 */
object SQLiteMigrations {
    fun all(): List<Migration> = listOf(
        Migration0_CreateInitialTables(),
        Migration1_AddWarpIconMeta(),
        Migration2_AddWarpAccessLevel(),
        Migration3_AddWarpGroups(),
        Migration4_CreateCoOwnerTable(),
        Migration5_CreateDiscoveryNotificationTables(),
        Migration6_AddWarpGroupIcon(),
        Migration7_AddWarpPaidCost(),
        Migration8_AddWarpSkinPaidCost(),
        Migration9_AddCoOwnerPermissions(),
        Migration10_CreateAuditLog(),
        Migration11_CreateDeletedWarps(),
        Migration12_CreateUsageStats(),
        Migration13_CreateWarpPlayerUsage(),
    )
}
