package com.easyrollback.forge1201.util;

import com.easyrollback.core.i18n.LangText;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.server.ServerLifecycleHooks;

public final class ServerChatHelper {

    private ServerChatHelper() {
    }

    public static Component toComponent(String prefix, String maybeEncoded) {
        MutableComponent root = Component.literal("[" + prefix + "] ");
        if (LangText.isEncoded(maybeEncoded)) {
            String key = LangText.extractKey(maybeEncoded);
            String[] args = LangText.extractArgs(maybeEncoded);
            root.append(Component.translatable(key, (Object[]) args));
        } else {
            root.append(Component.literal(maybeEncoded != null ? maybeEncoded : ""));
        }
        return root;
    }

    public static void broadcast(String prefix, String maybeEncoded) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null && server.getPlayerList() != null) {
            server.getPlayerList().broadcastSystemMessage(toComponent(prefix, maybeEncoded), false);
        }
    }

    public static void sendToPlayer(ServerPlayer player, String prefix, String maybeEncoded) {
        if (player != null) {
            player.sendSystemMessage(toComponent(prefix, maybeEncoded));
        }
    }
}
