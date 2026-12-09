package com.easyrollback.forge1710.util;

import com.easyrollback.core.i18n.LangText;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;

/**
 * Server-side helper that converts {@link LangText} messages into {@link ChatComponentTranslation}
 * so each player receives chat notifications in their own selected game language.
 */
public final class ServerChatHelper {

    private ServerChatHelper() {
    }

    public static IChatComponent toChatComponent(String prefix, String maybeEncoded) {
        IChatComponent root = new ChatComponentText("[" + prefix + "] ");
        if (LangText.isEncoded(maybeEncoded)) {
            String key = LangText.extractKey(maybeEncoded);
            String[] args = LangText.extractArgs(maybeEncoded);
            root.appendSibling(new ChatComponentTranslation(key, (Object[]) args));
        } else {
            root.appendSibling(new ChatComponentText(maybeEncoded != null ? maybeEncoded : ""));
        }
        return root;
    }

    public static void broadcast(String prefix, String maybeEncoded) {
        MinecraftServer server = MinecraftServer.getServer();
        if (server != null && server.getConfigurationManager() != null) {
            server.getConfigurationManager().sendChatMsg(toChatComponent(prefix, maybeEncoded));
        }
    }

    public static void sendToPlayer(EntityPlayerMP player, String prefix, String maybeEncoded) {
        if (player != null) {
            player.addChatMessage(toChatComponent(prefix, maybeEncoded));
        }
    }
}
