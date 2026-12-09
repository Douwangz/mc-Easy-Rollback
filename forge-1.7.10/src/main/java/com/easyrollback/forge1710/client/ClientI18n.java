package com.easyrollback.forge1710.client;

import com.easyrollback.core.i18n.LangText;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.resources.I18n;

/**
 * Client-side localization helper resolving both direct lang keys and server-encoded {@link LangText} strings.
 */
@SideOnly(Side.CLIENT)
public final class ClientI18n {

    private ClientI18n() {
    }

    public static String format(String key, Object... args) {
        return I18n.format(key, args);
    }

    public static String resolve(String maybeEncoded) {
        if (maybeEncoded == null) {
            return "";
        }
        if (!LangText.isEncoded(maybeEncoded)) {
            return maybeEncoded;
        }
        String key = LangText.extractKey(maybeEncoded);
        String[] rawArgs = LangText.extractArgs(maybeEncoded);
        Object[] resolvedArgs = new Object[rawArgs.length];
        for (int i = 0; i < rawArgs.length; i++) {
            resolvedArgs[i] = resolve(rawArgs[i]);
        }
        return I18n.format(key, resolvedArgs);
    }
}
