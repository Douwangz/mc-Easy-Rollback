package com.easyrollback.core.model;

/**
 * Version-independent representation of a player's backup/rollback permission state.
 */
public final class PlayerPermissionEntry {

    private final String uuid;
    private final String playerName;
    private final boolean authorized;
    private final boolean online;

    public PlayerPermissionEntry(String uuid, String playerName, boolean authorized, boolean online) {
        this.uuid = uuid != null ? uuid : "";
        this.playerName = playerName != null ? playerName : "";
        this.authorized = authorized;
        this.online = online;
    }

    public String getUuid() {
        return uuid;
    }

    public String getPlayerName() {
        return playerName;
    }

    public boolean isAuthorized() {
        return authorized;
    }

    public boolean isOnline() {
        return online;
    }
}
