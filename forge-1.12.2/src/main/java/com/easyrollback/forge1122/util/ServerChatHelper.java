package com.easyrollback.forge1122.util;

import com.easyrollback.core.i18n.LangText;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.fml.common.FMLCommonHandler;

/**
 * Server-side helper converting {@link LangText} into {@link TextComponentTranslation}.
 */
public final class ServerChatHelper {

    private ServerChatHelper() {
    }

    public static ITextComponent toTextComponent(String prefix, String maybeEncoded) {
        ITextComponent root = new TextComponentString("[" + prefix + "] ");
        if (LangText.isEncoded(maybeEncoded)) {
            String key = LangText.extractKey(maybeEncoded);
            String[] args = LangText.extractArgs(maybeEncoded);
            root.appendSibling(new TextComponentTranslation(key, (Object[]) args));
        } else {
            root.appendSibling(new TextComponentString(maybeEncoded != null ? maybeEncoded : ""));
        }
        return root;
    }

    public static void broadcast(String prefix, String maybeEncoded) {
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server != null && server.getPlayerList() != null) {
            server.getPlayerList().sendMessage(toTextComponent(prefix, maybeEncoded));
        }
    }

    public static void sendToPlayer(EntityPlayerMP player, String prefix, String maybeEncoded) {
        if (player != null) {
            player.sendMessage(toTextComponent(prefix, maybeEncoded));
        }
    }
}
