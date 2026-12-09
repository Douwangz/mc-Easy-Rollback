package com.easyrollback.forge1165.rollback;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1165.backup.DimensionIdMapper;
import com.easyrollback.forge1165.config.EasyRollbackConfig;
import com.easyrollback.forge1165.data.RollbackPermissionData;
import com.easyrollback.forge1165.util.ServerChatHelper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.server.ServerWorld;
import net.minecraftforge.fml.server.ServerLifecycleHooks;

public final class PermissionManager {

    private PermissionManager() {
    }

    public static boolean isOwner(ServerPlayerEntity player) {
        if (player == null) {
            return false;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return false;
        }
        if (server.isSingleplayer()) {
            String host = server.getSingleplayerName();
            return host != null && host.equalsIgnoreCase(player.getGameProfile().getName());
        }
        String configuredOwner = EasyRollbackConfig.getOwnerName();
        if (configuredOwner != null && !configuredOwner.isEmpty()) {
            return configuredOwner.equalsIgnoreCase(player.getGameProfile().getName());
        }
        return player.hasPermissions(4);
    }

    public static boolean hasBackupPermission(ServerPlayerEntity player) {
        if (player == null) {
            return false;
        }
        if (isOwner(player)) {
            return true;
        }
        ServerWorld overworld = DimensionIdMapper.getOverworld();
        if (overworld == null) {
            return false;
        }
        RollbackPermissionData data = RollbackPermissionData.getOrCreate(overworld);
        return data.isAuthorized(player.getUUID().toString(), player.getGameProfile().getName());
    }

    public static List<PlayerPermissionEntry> buildPermissionListForOwner(ServerPlayerEntity owner) {
        ServerWorld overworld = DimensionIdMapper.getOverworld();
        RollbackPermissionData data = overworld != null ? RollbackPermissionData.getOrCreate(overworld) : null;

        List<PlayerPermissionEntry> result = new ArrayList<PlayerPermissionEntry>();
        Set<String> seenKeys = new HashSet<String>();

        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null && server.getPlayerList() != null) {
            for (ServerPlayerEntity p : server.getPlayerList().getPlayers()) {
                if (p == null || isOwner(p)) {
                    continue;
                }
                String uuid = p.getUUID().toString();
                String name = p.getGameProfile().getName();
                boolean auth = data != null && data.isAuthorized(uuid, name);
                result.add(new PlayerPermissionEntry(uuid, name, auth, true));
                seenKeys.add(uuid.toLowerCase());
                seenKeys.add(name.toLowerCase());
            }
        }

        if (data != null) {
            for (RollbackPermissionData.AuthorizedRecord rec : data.getEntries()) {
                boolean alreadyOnline = (!rec.uuid.isEmpty() && seenKeys.contains(rec.uuid.toLowerCase()))
                        || (!rec.name.isEmpty() && seenKeys.contains(rec.name.toLowerCase()));
                if (!alreadyOnline) {
                    result.add(new PlayerPermissionEntry(rec.uuid, rec.name, true, false));
                }
            }
        }

        Collections.sort(result, new Comparator<PlayerPermissionEntry>() {
            @Override
            public int compare(PlayerPermissionEntry a, PlayerPermissionEntry b) {
                if (a.isOnline() != b.isOnline()) {
                    return a.isOnline() ? -1 : 1;
                }
                return a.getPlayerName().compareToIgnoreCase(b.getPlayerName());
            }
        });
        return result;
    }

    public static RollbackResult modifyPermission(
            ServerPlayerEntity actor,
            String targetUuid,
            String targetName,
            boolean grant) {
        if (!isOwner(actor)) {
            return RollbackResult.fail(LangText.of("easyrollback.err.no_permission_owner"));
        }

        String safeUuid = targetUuid != null ? targetUuid.trim() : "";
        String safeName = targetName != null ? targetName.trim() : "";
        if (safeUuid.isEmpty() && safeName.isEmpty()) {
            return RollbackResult.fail(LangText.of("easyrollback.err.empty_player_name"));
        }
        if (safeName.equalsIgnoreCase(actor.getGameProfile().getName())) {
            return RollbackResult.fail(LangText.of("easyrollback.err.owner_self"));
        }

        ServerWorld overworld = DimensionIdMapper.getOverworld();
        if (overworld == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.overworld_not_loaded"));
        }

        ServerPlayerEntity onlineTarget = null;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null && server.getPlayerList() != null) {
            for (ServerPlayerEntity p : server.getPlayerList().getPlayers()) {
                if (p == null) {
                    continue;
                }
                if ((!safeUuid.isEmpty() && safeUuid.equalsIgnoreCase(p.getUUID().toString()))
                        || (!safeName.isEmpty() && safeName.equalsIgnoreCase(p.getGameProfile().getName()))) {
                    onlineTarget = p;
                    safeUuid = p.getUUID().toString();
                    safeName = p.getGameProfile().getName();
                    break;
                }
            }
        }

        RollbackPermissionData data = RollbackPermissionData.getOrCreate(overworld);
        if (grant) {
            data.grant(safeUuid, safeName);
            overworld.getDataStorage().save();
            if (onlineTarget != null) {
                ServerChatHelper.sendToPlayer(
                        onlineTarget,
                        EasyRollbackConfig.get().getNotifyPrefix(),
                        LangText.of("easyrollback.chat.perm_granted_notice"));
            }
            return RollbackResult.ok(LangText.of("easyrollback.ok.perm_granted", safeName), 0);
        } else {
            data.revoke(safeUuid, safeName);
            overworld.getDataStorage().save();
            if (onlineTarget != null) {
                ServerChatHelper.sendToPlayer(
                        onlineTarget,
                        EasyRollbackConfig.get().getNotifyPrefix(),
                        LangText.of("easyrollback.chat.perm_revoked_notice"));
            }
            return RollbackResult.ok(LangText.of("easyrollback.ok.perm_revoked", safeName), 0);
        }
    }
}
