package com.easyrollback.forge1165.util;

import com.easyrollback.core.i18n.LangText;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import net.minecraft.util.text.ChatType;
import net.minecraft.util.text.IFormattableTextComponent;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.TranslationTextComponent;
import net.minecraftforge.fml.server.ServerLifecycleHooks;

public final class ServerChatHelper {

    private ServerChatHelper() {
    }

    public static IFormattableTextComponent toTextComponent(String prefix, String maybeEncoded) {
        IFormattableTextComponent root = new StringTextComponent("[" + prefix + "] ");
        if (LangText.isEncoded(maybeEncoded)) {
            String key = LangText.extractKey(maybeEncoded);
            String[] args = LangText.extractArgs(maybeEncoded);
            root.append(new TranslationTextComponent(key, (Object[]) args));
        } else {
            root.append(new StringTextComponent(maybeEncoded != null ? maybeEncoded : ""));
        }
        return root;
    }

    public static void broadcast(String prefix, String maybeEncoded) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null && server.getPlayerList() != null) {
            server.getPlayerList().broadcastMessage(
                    toTextComponent(prefix, maybeEncoded), ChatType.SYSTEM, Util.NIL_UUID);
        }
    }

    public static void sendToPlayer(ServerPlayerEntity player, String prefix, String maybeEncoded) {
        if (player != null) {
            player.sendMessage(toTextComponent(prefix, maybeEncoded), Util.NIL_UUID);
        }
    }
}
