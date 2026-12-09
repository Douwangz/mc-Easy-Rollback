package com.easyrollback.forge1122.client;

import com.easyrollback.core.i18n.LangText;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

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
