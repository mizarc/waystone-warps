package dev.mizarc.waystonewarps.interaction.localization

object LocalizationKeys {
    // -------------------------------------
    // Action Feedback
    // -------------------------------------

    // Move Tool
    const val FEEDBACK_MOVE_TOOL_WARP_NOT_FOUND = "feedback.move_tool.warp_not_found"
    const val FEEDBACK_MOVE_TOOL_NO_PERMISSION = "feedback.move_tool.no_permission"
    const val FEEDBACK_MOVE_TOOL_NO_SPACE = "feedback.move_tool.no_space"
    const val FEEDBACK_MOVE_TOOL_SUCCESS = "feedback.move_tool.success"
    const val FEEDBACK_MOVE_TOOL_NOT_OWNER = "feedback.move_tool.not_owner"
    const val FEEDBACK_MOVE_TOOL_TOO_FAR = "feedback.move_tool.too_far"

    // Waystone Base Interact
    const val FEEDBACK_WAYSTONE_SKIN_UPDATED = "feedback.waystone.skin_updated"
    const val FEEDBACK_WAYSTONE_SKIN_CANNOT_AFFORD = "feedback.waystone.skin_cannot_afford"
    const val FEEDBACK_WAYSTONE_SKIN_NEEDS_ECONOMY = "feedback.waystone.skin_needs_economy"
    const val FEEDBACK_WAYSTONE_INVALID = "feedback.waystone.invalid"

    // Waystone Destruction
    const val FEEDBACK_WAYSTONE_BREAK_PROGRESS = "feedback.waystone.break_progress"
    const val FEEDBACK_WAYSTONE_DESTROYED = "feedback.waystone.destroyed"

    // Waystone Interact
    const val FEEDBACK_WAYSTONE_PRIVATE = "feedback.waystone.private"
    const val FEEDBACK_WAYSTONE_NOT_OWNER = "feedback.waystone.not_owner"

    // Waystone Creation
    const val FEEDBACK_CREATE_WORLD_NOT_FOUND = "feedback.create.world_not_found"
    const val FEEDBACK_CREATE_NOT_WITHIN_RANGE = "feedback.create.not_within_range"
    const val FEEDBACK_CREATE_NOT_LODESTONE = "feedback.create.not_lodestone"
    const val FEEDBACK_CREATE_NOT_SMOOTH_STONE = "feedback.create.not_smooth_stone"
    const val FEEDBACK_CREATE_SUCCESS = "feedback.create.success"

    // Teleport Action Bar Messages
    const val FEEDBACK_TELEPORT_PENDING = "feedback.teleport.pending"
    const val FEEDBACK_TELEPORT_SUCCESS = "feedback.teleport.success"
    const val FEEDBACK_TELEPORT_FAILED = "feedback.teleport.failed"
    const val FEEDBACK_TELEPORT_INSUFFICIENT_FUNDS = "feedback.teleport.insufficient_funds"
    const val FEEDBACK_TELEPORT_WORLD_NOT_FOUND = "feedback.teleport.world_not_found"
    const val FEEDBACK_TELEPORT_LOCKED = "feedback.teleport.locked"
    const val FEEDBACK_TELEPORT_CANCELLED = "feedback.teleport.cancelled"
    const val FEEDBACK_TELEPORT_NO_PERMISSION = "feedback.teleport.no_permission"
    const val FEEDBACK_TELEPORT_NO_INTERWORLD_PERMISSION = "feedback.teleport.no_interworld_permission"
    const val FEEDBACK_TELEPORT_ON_COOLDOWN = "feedback.teleport.on_cooldown"


    // -------------------------------------
    // Conditions
    // -------------------------------------

    // Warp Naming Conditions
    const val CONDITION_NAMING_EXISTING = "condition.naming.existing"
    const val CONDITION_NAMING_BLANK = "condition.naming.blank"
    const val CONDITION_NAMING_LIMIT = "condition.naming.limit"
    const val CONDITION_NAMING_NO_PERMISSION = "condition.naming.no_permission"
    const val CONDITION_NAMING_NOT_FOUND = "condition.naming.not_found"


    // -------------------------------------
    // Menu Elements
    // -------------------------------------

    // Common Menu Items
    const val MENU_COMMON_ITEM_BACK_NAME = "menu.common.item.back.name"
    const val MENU_COMMON_ITEM_CLOSE_NAME = "menu.common.item.close.name"
    const val MENU_COMMON_ITEM_CONFIRM_NAME = "menu.common.item.confirm.name"
    const val MENU_COMMON_ITEM_ERROR_NAME = "menu.common.item.error.name"
    const val MENU_COMMON_ITEM_ERROR_LORE = "menu.common.item.error.lore"
    const val MENU_COMMON_ITEM_NEXT_NAME = "menu.common.item.next.name"
    const val MENU_COMMON_ITEM_PAGE_NAME = "menu.common.item.page.name"
    const val MENU_COMMON_ITEM_PREV_NAME = "menu.common.item.prev.name"

    // Player Search Menu
    const val MENU_PLAYER_SEARCH_TITLE = "menu.player_search.title"

    // Warp Icon Menu
    const val MENU_WARP_ICON_TITLE = "menu.warp_icon.title"
    const val MENU_WARP_ICON_INFO_ITEM_NAME = "menu.warp_icon.info_item.name"
    const val MENU_WARP_ICON_INFO_ITEM_LORE = "menu.warp_icon.info_item.lore"

    // Warp Management Menu
    const val MENU_WARP_MANAGEMENT_TITLE = "menu.warp_management.title"
    const val MENU_WARP_MANAGEMENT_ACCESS_NAME = "menu.warp_management.access.name"
    const val MENU_WARP_MANAGEMENT_ACCESS_NAME_PUBLIC = "menu.warp_management.access.name.public"
    const val MENU_WARP_MANAGEMENT_ACCESS_NAME_PRIVATE = "menu.warp_management.access.name.private"
    const val MENU_WARP_MANAGEMENT_ACCESS_NAME_GLOBAL = "menu.warp_management.access.name.global"
    const val MENU_WARP_MANAGEMENT_ACCESS_LORE_PUBLIC = "menu.warp_management.access.lore.public"
    const val MENU_WARP_MANAGEMENT_ACCESS_LORE_PRIVATE = "menu.warp_management.access.lore.private"
    const val MENU_WARP_MANAGEMENT_ACCESS_LORE_GLOBAL = "menu.warp_management.access.lore.global"
    const val MENU_WARP_MANAGEMENT_ACCESS_LORE_NO_PERM = "menu.warp_management.access.lore_no_perm"
    const val MENU_WARP_MANAGEMENT_PLAYERS = "menu.warp_management.players"
    const val MENU_WARP_MANAGEMENT_PLAYERS_LORE = "menu.warp_management.players.lore"
    const val MENU_WARP_MANAGEMENT_RENAME = "menu.warp_management.rename"
    const val MENU_WARP_MANAGEMENT_RENAME_LORE = "menu.warp_management.rename.lore"
    const val MENU_WARP_MANAGEMENT_ICON = "menu.warp_management.icon"
    const val MENU_WARP_MANAGEMENT_ICON_LORE = "menu.warp_management.icon.lore"
    const val MENU_WARP_MANAGEMENT_SKINS = "menu.warp_management.skins"
    const val MENU_WARP_MANAGEMENT_SKINS_LORE = "menu.warp_management.skins.lore"
    const val MENU_WARP_MANAGEMENT_MOVE = "menu.warp_management.move"
    const val MENU_WARP_MANAGEMENT_MOVE_LORE = "menu.warp_management.move.lore"
    const val MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION = "menu.warp_management.common.no_permission"

    // Warp Naming Menu
    const val MENU_WARP_NAMING_TITLE = "menu.warp_naming.title"
    const val MENU_WARP_NAMING_ITEM_WARP_LORE = "menu.warp_naming.item.warp.lore"

    // Warp Player Menu
    const val MENU_WARP_PLAYER_TITLE = "menu.warp_player.title"
    const val MENU_WARP_PLAYER_ITEM_DISCOVERED = "menu.warp_player.item.discovered.name"
    const val MENU_WARP_PLAYER_VIEW_MODE_DISCOVERED_LORE = "menu.warp_player.item.view_mode.discovered.lore"
    const val MENU_WARP_PLAYER_ITEM_WHITELISTED = "menu.warp_player.item.whitelisted.name"
    const val MENU_WARP_PLAYER_VIEW_MODE_WHITELISTED_LORE = "menu.warp_player.item.view_mode.whitelisted.lore"
    const val MENU_WARP_PLAYER_ITEM_ONLINE = "menu.warp_player.item.online.name"
    const val MENU_WARP_PLAYER_VIEW_MODE_ONLINE_LORE = "menu.warp_player.item.online.lore"
    const val MENU_WARP_PLAYER_ITEM_SEARCH = "menu.warp_player.item.search.name"
    const val MENU_WARP_PLAYER_ITEM_CLEAR_SEARCH = "menu.warp_player.item.clear_search.name"
    const val MENU_WARP_PLAYER_ITEM_PLAYER_LORE_WHITELISTED = "menu.warp_player.item.player.lore.whitelisted"
    const val MENU_WARP_PLAYER_ITEM_PLAYER_LORE_DISCOVERED = "menu.warp_player.item.player.lore.discovered"
    const val MENU_WARP_PLAYER_ITEM_PLAYER_LORE_NO_PERMISSION = "menu.warp_player.item.player.lore.no_permission"
    const val MENU_WARP_PLAYER_ITEM_PLAYER_LORE_TOGGLE_WHITELIST = "menu.warp_player.item.player.lore.toggle_whitelist"
    const val MENU_WARP_PLAYER_ITEM_PLAYER_LORE_REVOKE_ACCESS = "menu.warp_player.item.player.lore.revoke_access"

    // Warp Renaming Menu
    const val MENU_WARP_RENAMING_TITLE = "menu.warp_renaming.title"

    // Warp Options Menu
    const val MENU_WARP_OPTIONS_TITLE = "menu.warp_options.title"
    const val MENU_WARP_OPTIONS_ITEM_BIND_COMPASS_NAME = "menu.warp_options.item.bind_compass.name"
    const val MENU_WARP_OPTIONS_ITEM_BIND_COMPASS_LORE = "menu.warp_options.item.bind_compass.lore"
    const val MENU_WARP_OPTIONS_ITEM_NO_COMPASS_NAME = "menu.warp_options.item.no_compass.name"
    const val MENU_WARP_OPTIONS_ITEM_NO_COMPASS_LORE = "menu.warp_options.item.no_compass.lore"
    const val MENU_WARP_OPTIONS_ITEM_FAVOURITE_NAME = "menu.warp_options.item.favourite.name"
    const val MENU_WARP_OPTIONS_ITEM_FAVOURITE_LORE = "menu.warp_options.item.favourite.lore"
    const val MENU_WARP_OPTIONS_ITEM_UNFAVOURITE_NAME = "menu.warp_options.item.unfavourite.name"
    const val MENU_WARP_OPTIONS_ITEM_UNFAVOURITE_LORE = "menu.warp_options.item.unfavourite.lore"
    const val MENU_WARP_OPTIONS_ITEM_DELETE_NAME = "menu.warp_options.item.delete.name"
    const val MENU_WARP_OPTIONS_ITEM_DELETE_LORE = "menu.warp_options.item.delete.lore"
    const val MENU_WARP_OPTIONS_ITEM_CANNOT_DELETE_NAME = "menu.warp_options.item.cannot_delete.name"
    const val MENU_WARP_OPTIONS_ITEM_CANNOT_DELETE_LORE = "menu.warp_options.item.cannot_delete.lore"
    const val MENU_WARP_OPTIONS_CONFIRM_DELETE = "menu.warp_options.confirm.delete"

    // Warp Search Menu
    const val MENU_WARP_SEARCH_TITLE = "menu.warp_search.title"

    // Warp Menu
    const val MENU_WARP_TITLE = "menu.warp.title"
    const val MENU_WARP_ITEM_VIEW_MODE_DISCOVERED_NAME = "menu.warp.item.view_mode.discovered.name"
    const val MENU_WARP_ITEM_VIEW_MODE_DISCOVERED_LORE = "menu.warp.item.view_mode.discovered.lore"
    const val MENU_WARP_ITEM_VIEW_MODE_FAVOURITES_NAME = "menu.warp.item.view_mode.favourites.name"
    const val MENU_WARP_ITEM_VIEW_MODE_FAVOURITES_LORE = "menu.warp.item.view_mode.favourites.lore"
    const val MENU_WARP_ITEM_VIEW_MODE_OWNED_NAME = "menu.warp.item.view_mode.owned.name"
    const val MENU_WARP_ITEM_VIEW_MODE_OWNED_LORE = "menu.warp.item.view_mode.owned.lore"
    const val MENU_WARP_ITEM_SEARCH_NAME = "menu.warp.item.search.name"
    const val MENU_WARP_ITEM_CLEAR_SEARCH_NAME = "menu.warp.item.clear_search.name"
    const val MENU_WARP_ITEM_WARP_LORE_RIGHT_CLICK = "menu.warp.item.warp.lore.right_click"
    const val MENU_WARP_ITEM_WARP_LORE_LEFT_CLICK = "menu.warp.item.warp.lore.left_click"
    const val MENU_WARP_ITEM_WARP_LORE_LOCKED = "menu.warp.item.warp.lore.locked"
    const val MENU_WARP_ITEM_WARP_LORE_NO_TELEPORT_PERMISSION = "menu.warp.item.warp.lore.no_teleport_permission"
    const val MENU_WARP_ITEM_WARP_LORE_NO_INTERWORLD_PERMISSION = "menu.warp.item.warp.lore.no_interworld_permission"
    const val MENU_WARP_ITEM_WARP_LORE_COST = "menu.warp.item.warp.lore.cost"
    const val MENU_WARP_ITEM_FILTER_USABLE_NAME = "menu.warp.item.filter.usable.name"
    const val MENU_WARP_ITEM_FILTER_USABLE_LORE = "menu.warp.item.filter.usable.lore"
    const val MENU_WARP_ITEM_FILTER_UNUSABLE_NAME = "menu.warp.item.filter.unusable.name"
    const val MENU_WARP_ITEM_FILTER_UNUSABLE_LORE = "menu.warp.item.filter.unusable.lore"

    // Warp Groups Browse Menu
    const val MENU_WARP_GROUPS_TITLE = "menu.warp_groups.title"
    const val MENU_WARP_GROUPS_ITEM_WARP_COUNT = "menu.warp_groups.item.warp_count"
    const val MENU_WARP_GROUPS_ITEM_CLICK_TO_BROWSE = "menu.warp_groups.item.click_to_browse"
    const val MENU_WARP_GROUPS_BUTTON_NAME = "menu.warp_groups.button.name"
    const val MENU_WARP_GROUPS_BUTTON_LORE = "menu.warp_groups.button.lore"

    // Warp Group Admin Management Menu
    const val MENU_WARP_GROUP_MANAGEMENT_TITLE = "menu.warp_group_management.title"
    const val MENU_WARP_GROUP_MANAGEMENT_ITEM_ACTIONS = "menu.warp_group_management.item.actions"
    const val MENU_WARP_GROUP_MANAGEMENT_CREATE_NAME = "menu.warp_group_management.create.name"
    const val MENU_WARP_GROUP_MANAGEMENT_CREATE_LORE = "menu.warp_group_management.create.lore"
    const val MENU_WARP_GROUP_MANAGEMENT_ADMIN_BUTTON_NAME = "menu.warp_group_management.admin_button.name"
    const val MENU_WARP_GROUP_MANAGEMENT_ADMIN_BUTTON_LORE = "menu.warp_group_management.admin_button.lore"
    const val MENU_WARP_GROUP_MANAGEMENT_CONFIRM_DELETE = "menu.warp_group_management.confirm.delete"

    // Warp Group Create / Rename Menus
    const val MENU_WARP_GROUP_CREATE_TITLE = "menu.warp_group_create.title"
    const val MENU_WARP_GROUP_ICON_TITLE = "menu.warp_group_icon.title"
    const val MENU_WARP_GROUP_RENAME_TITLE = "menu.warp_group_rename.title"
    const val MENU_WARP_GROUP_RENAME_NAME_TAKEN = "menu.warp_group_rename.name_taken"

    // Warp Group Picker Menu (owner assigns group to their warp)
    const val MENU_WARP_GROUP_PICKER_TITLE = "menu.warp_group_picker.title"
    const val MENU_WARP_GROUP_PICKER_ITEM_NONE_NAME = "menu.warp_group_picker.item.none.name"
    const val MENU_WARP_GROUP_PICKER_ITEM_NONE_LORE = "menu.warp_group_picker.item.none.lore"
    const val MENU_WARP_GROUP_PICKER_ITEM_CLICK = "menu.warp_group_picker.item.click"
    const val MENU_WARP_GROUP_PICKER_ITEM_CURRENT = "menu.warp_group_picker.item.current"

    // Warp Management Group button
    const val MENU_WARP_MANAGEMENT_GROUP = "menu.warp_management.group"
    const val MENU_WARP_MANAGEMENT_GROUP_LORE = "menu.warp_management.group.lore"
    const val MENU_WARP_MANAGEMENT_GROUP_NONE = "menu.warp_management.group.none"

    // Warp Title (group-filtered)
    const val MENU_WARP_TITLE_GROUPED = "menu.warp.title.grouped"


    // Warp Skins Menu
    const val MENU_WARP_SKINS_TITLE = "menu.warp_skins.title"
    const val MENU_WARP_SKINS_PACKS_TITLE = "menu.warp_skins.packs.title"
    const val MENU_WARP_SKINS_ITEM_CURRENT_LORE = "menu.warp_skins.item.current.lore"
    const val MENU_WARP_SKINS_ITEM_TOOLTIP_NAME = "menu.warp_skins.item.tooltip.name"
    const val MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_1 = "menu.warp_skins.item.tooltip.line1"
    const val MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_2 = "menu.warp_skins.item.tooltip.line2"
    const val MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_3 = "menu.warp_skins.item.tooltip.line3"
    const val MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_4 = "menu.warp_skins.item.tooltip.line4"
    const val MENU_WARP_SKINS_ITEM_COST_LORE = "menu.warp_skins.item.cost.lore"
    const val MENU_WARP_SKINS_CONFIRM_TITLE = "menu.warp_skins.confirm.title"
    const val MENU_WARP_SKINS_SEARCH_TITLE = "menu.warp_skins.search.title"
    const val MENU_WARP_SKINS_ITEM_SEARCH_NAME = "menu.warp_skins.item.search.name"
    const val MENU_WARP_SKINS_ITEM_SEARCH_LORE_1 = "menu.warp_skins.item.search.lore1"
    const val MENU_WARP_SKINS_ITEM_SEARCH_LORE_2 = "menu.warp_skins.item.search.lore2"
    const val MENU_WARP_SKINS_ITEM_SEARCH_ACTIVE = "menu.warp_skins.item.search.active"
    const val MENU_WARP_SKINS_ITEM_CLEAR_SEARCH_NAME = "menu.warp_skins.item.clear_search.name"
    const val MENU_WARP_SKINS_PREVIEW_TITLE = "menu.warp_skins.preview.title"

    // Confirmation Menu
    const val MENU_CONFIRMATION_ITEM_YES_NAME = "menu.confirmation.item.yes.name"
    const val MENU_CONFIRMATION_ITEM_YES_LORE = "menu.confirmation.item.yes.lore"
    const val MENU_CONFIRMATION_ITEM_NO_NAME = "menu.confirmation.item.no.name"
    const val MENU_CONFIRMATION_ITEM_NO_LORE = "menu.confirmation.item.no.lore"


    // -------------------------------------
    // Commands
    // -------------------------------------
    const val COMMAND_INVALIDS_LIST_HEADER = "command.invalids.list.header"
    const val COMMAND_INVALIDS_LIST_WORLD_ENTRY = "command.invalids.list.world_entry"
    const val COMMAND_INVALIDS_LIST_CLIPBOARD_HOVER = "command.invalids.list.clipboard_hover"
    const val COMMAND_INVALIDS_REMOVE_SUCCESS = "command.invalids.remove.success"
    const val COMMAND_INVALIDS_REMOVE_ERROR = "command.invalids.remove.error"
    const val COMMAND_INVALIDS_REMOVE_INVALID_WORLD = "command.invalids.remove.invalid_world"
    const val COMMAND_INVALIDS_NO_INVALID_WARPS = "command.invalids.no_invalid_warps"


    // Co-owners, discovery notifications and Bedrock forms
    const val FEEDBACK_COOWNER_ADDED = "feedback.coowner.added"
    const val FEEDBACK_COOWNER_ADDED_TARGET = "feedback.coowner.added_target"
    const val FEEDBACK_COOWNER_ALREADY = "feedback.coowner.already"
    const val FEEDBACK_COOWNER_IS_OWNER = "feedback.coowner.is_owner"
    const val FEEDBACK_COOWNER_REMOVED = "feedback.coowner.removed"
    const val FEEDBACK_NOTIFICATION_DISCOVERED = "feedback.notification.discovered"
    const val MENU_WARP_COOWNER_TITLE = "menu.warp_coowner.title"
    const val MENU_WARP_COOWNER_ITEM_ADD_NAME = "menu.warp_coowner.item.add.name"
    const val MENU_WARP_COOWNER_ITEM_ADD_LORE = "menu.warp_coowner.item.add.lore"
    const val MENU_WARP_COOWNER_ITEM_EMPTY = "menu.warp_coowner.item.empty"
    const val MENU_WARP_COOWNER_ITEM_PLAYER_LORE_REMOVE = "menu.warp_coowner.item.player.lore.remove"
    const val MENU_WARP_MANAGEMENT_COOWNERS = "menu.warp_management.coowners"
    const val MENU_WARP_MANAGEMENT_COOWNERS_LORE = "menu.warp_management.coowners.lore"
    const val MENU_WARP_MANAGEMENT_NOTIFICATIONS_ON = "menu.warp_management.notifications.on"
    const val MENU_WARP_MANAGEMENT_NOTIFICATIONS_OFF = "menu.warp_management.notifications.off"
    const val MENU_WARP_MANAGEMENT_NOTIFICATIONS_LORE = "menu.warp_management.notifications.lore"
    const val BEDROCK_WARP_BUTTON_FILTERS = "bedrock.warp.button.filters"
    const val BEDROCK_WARP_NONE = "bedrock.warp.none"
    const val BEDROCK_FILTER_TITLE = "bedrock.filter.title"
    const val BEDROCK_FILTER_VIEW = "bedrock.filter.view"
    const val BEDROCK_FILTER_USABLE_ONLY = "bedrock.filter.usable_only"
    const val BEDROCK_FILTER_SEARCH = "bedrock.filter.search"
    const val BEDROCK_FILTER_SEARCH_PLACEHOLDER = "bedrock.filter.search_placeholder"
    const val BEDROCK_OPTIONS_TELEPORT = "bedrock.options.teleport"
    const val BEDROCK_OPTIONS_OWNER = "bedrock.options.owner"
    const val BEDROCK_OPTIONS_LOCATION = "bedrock.options.location"
    const val BEDROCK_INPUT_WARP_NAME = "bedrock.input.warp_name"
    const val BEDROCK_INPUT_PLAYER_NAME = "bedrock.input.player_name"
    const val BEDROCK_INPUT_GROUP_NAME = "bedrock.input.group_name"
    const val BEDROCK_GROUP_RENAME = "bedrock.group.rename"
    const val BEDROCK_GROUP_ICON = "bedrock.group.icon"
    const val BEDROCK_GROUP_DELETE = "bedrock.group.delete"
    const val BEDROCK_FAVOURITES_BUTTON = "bedrock.favourites.button"
    const val BEDROCK_FAVOURITES_TITLE = "bedrock.favourites.title"
    const val BEDROCK_FAVOURITES_INSTRUCTIONS = "bedrock.favourites.instructions"
    const val BEDROCK_ICON_INSTRUCTIONS = "bedrock.icon.instructions"
    const val BEDROCK_ICON_USE_HELD = "bedrock.icon.use_held"
    const val BEDROCK_ICON_EMPTY_HAND = "bedrock.icon.empty_hand"
    const val BEDROCK_PLAYER_VIEW = "bedrock.player.view"
    const val BEDROCK_PLAYER_TAG_CO_OWNER = "bedrock.player.tag_co_owner"
    const val BEDROCK_PLAYER_CO_OWNER_NOTE = "bedrock.player.co_owner_note"
    const val BEDROCK_PLAYER_ADD_WHITELIST = "bedrock.player.add_whitelist"
    const val BEDROCK_PLAYER_REMOVE_WHITELIST = "bedrock.player.remove_whitelist"
    const val BEDROCK_PLAYER_REVOKE_ACCESS = "bedrock.player.revoke_access"
    const val BEDROCK_PLAYER_REVOKE_CONFIRM = "bedrock.player.revoke_confirm"
    const val BEDROCK_COOWNER_CONFIRM_REMOVE = "bedrock.coowner.confirm_remove"
    const val BEDROCK_SKINS_PACKS_HELP = "bedrock.skins.packs_help"
    const val BEDROCK_SKINS_HELP = "bedrock.skins.help"
    const val BEDROCK_SKINS_PAGE = "bedrock.skins.page"
    const val BEDROCK_SKINS_NONE = "bedrock.skins.none"

    // Co-owner picker and notification modes
    const val FEEDBACK_COOWNER_NOT_DISCOVERED = "feedback.coowner.not_discovered"
    const val FEEDBACK_NOTIFICATION_DISCOVERED_ACTIONBAR = "feedback.notification.discovered.actionbar"
    const val MENU_WARP_COOWNER_ADD_TITLE = "menu.warp_coowner.add.title"
    const val MENU_WARP_COOWNER_ADD_ITEM_LORE = "menu.warp_coowner.add.item.lore"
    const val MENU_WARP_COOWNER_ADD_EMPTY = "menu.warp_coowner.add.empty"
    const val MENU_WARP_ITEM_NOTIFICATIONS_NAME = "menu.warp.item.notifications.name"
    const val MENU_WARP_ITEM_NOTIFICATIONS_LORE = "menu.warp.item.notifications.lore"
    const val MENU_NOTIFICATION_MODE_BOTH = "menu.notification_mode.both"
    const val MENU_NOTIFICATION_MODE_ACTION_BAR = "menu.notification_mode.action_bar"
    const val MENU_NOTIFICATION_MODE_CHAT = "menu.notification_mode.chat"
    const val MENU_NOTIFICATION_MODE_NONE = "menu.notification_mode.none"

    // Reload command
    const val COMMAND_RELOAD_SUCCESS = "command.reload.success"
    const val COMMAND_RELOAD_FAILED = "command.reload.failed"
    const val COST_FORMAT_ITEM = "cost.format.item"
    const val COST_FORMAT_XP_ONE = "cost.format.xp.one"
    const val COST_FORMAT_XP_MANY = "cost.format.xp.many"
    const val COST_FORMAT_XP_POINTS_ONE = "cost.format.xp_points.one"
    const val COST_FORMAT_XP_POINTS_MANY = "cost.format.xp_points.many"
    const val COST_FORMAT_FREE = "cost.format.free"
    const val CONDITION_NAMING_CANNOT_AFFORD = "condition.naming.cannot_afford"
    const val FEEDBACK_WAYSTONE_REFUNDED = "feedback.waystone.refunded"
    const val FEEDBACK_WAYSTONE_REFUNDED_REMOVED = "feedback.waystone.refunded_removed"
    const val MENU_WARP_NAMING_COST_LORE = "menu.warp_naming.cost.lore"
    const val MENU_ITEM_PAYMENT_TITLE = "menu.item_payment.title"
    const val MENU_ITEM_PAYMENT_COST_NAME = "menu.item_payment.cost.name"
    const val MENU_ITEM_PAYMENT_COST_PAID = "menu.item_payment.cost.paid"
    const val MENU_ITEM_PAYMENT_COST_PUT = "menu.item_payment.cost.put"
    const val MENU_ITEM_PAYMENT_COST_SHULKER = "menu.item_payment.cost.shulker"
    const val MENU_ITEM_PAYMENT_CONFIRM_NAME = "menu.item_payment.confirm.name"
    const val MENU_ITEM_PAYMENT_CONFIRM_LORE = "menu.item_payment.confirm.lore"
    const val MENU_ITEM_PAYMENT_INVALID = "menu.item_payment.invalid"
    const val MENU_ITEM_PAYMENT_NEEDS_SHULKER = "menu.item_payment.needs_shulker"
    const val MENU_ITEM_PAYMENT_EMPTY_SHULKER = "menu.item_payment.empty_shulker"
    const val MENU_ITEM_PAYMENT_NOT_ENOUGH = "menu.item_payment.not_enough"
    const val MENU_ITEM_PAYMENT_COST_CHANGED = "menu.item_payment.cost_changed"
    const val MENU_ITEM_PAYMENT_FAILED = "menu.item_payment.failed"

    // Waystone list ordering, distance and menu click limit
    const val MENU_WARP_ITEM_SORT_NAME = "menu.warp.item.sort.name"
    const val MENU_WARP_ITEM_SORT_LORE = "menu.warp.item.sort.lore"
    const val MENU_WARP_SORT_FAVOURITES = "menu.warp.sort.favourites"
    const val MENU_WARP_SORT_RECENT = "menu.warp.sort.recent"
    const val MENU_WARP_SORT_NEAREST = "menu.warp.sort.nearest"
    const val MENU_WARP_ITEM_WARP_LORE_DISTANCE = "menu.warp.item.warp.lore.distance"
    const val BEDROCK_FILTER_SORT = "bedrock.filter.sort"
    const val FEEDBACK_MENU_TOO_FAST = "feedback.menu.too_fast"
    const val FEEDBACK_DISCOVERY_NEARBY = "feedback.discovery.nearby"
    const val HOLOGRAM_COORDINATES = "hologram.coordinates"

    // Admin waystone commands
    const val COMMAND_WAYSTONES_NONE = "command.waystones.none"
    const val COMMAND_WAYSTONES_LIST_HEADER = "command.waystones.list.header"
    const val COMMAND_WAYSTONES_NEAR_HEADER = "command.waystones.near.header"
    const val COMMAND_WAYSTONES_ENTRY = "command.waystones.entry"
    const val COMMAND_WAYSTONES_ENTRY_HOVER = "command.waystones.entry.hover"
    const val COMMAND_WAYSTONES_NOT_FOUND = "command.waystones.not_found"
    const val COMMAND_WAYSTONES_AMBIGUOUS = "command.waystones.ambiguous"
    const val COMMAND_WAYSTONES_PLAYER_UNKNOWN = "command.waystones.player_unknown"
    const val COMMAND_WAYSTONES_TP_SUCCESS = "command.waystones.tp.success"
    const val COMMAND_WAYSTONES_TP_WORLD_MISSING = "command.waystones.tp.world_missing"
    const val COMMAND_WAYSTONES_DELETE_SUCCESS = "command.waystones.delete.success"
    const val COMMAND_WAYSTONES_TRANSFER_SUCCESS = "command.waystones.transfer.success"
    const val COMMAND_WAYSTONES_TRANSFER_SAME_OWNER = "command.waystones.transfer.same_owner"
    const val COMMAND_WAYSTONES_TRANSFER_NAME_TAKEN = "command.waystones.transfer.name_taken"
    const val FEEDBACK_WAYSTONE_TRANSFERRED_TO_YOU = "feedback.waystone.transferred_to_you"
}
