package com.easyrollback.forge1710.network;

import com.easyrollback.forge1710.EasyRollbackMod;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Main-thread task scheduler for Forge 1.7.10.
 *
 * <p>1.7.10 constraint: Netty {@code IMessageHandler.onMessage} executes on network I/O
 * threads (1.7.10 has no {@code IThreadListener.addScheduledTask}). All world, WorldSavedData,
 * and GuiScreen operations must be queued onto the server or client tick thread.
 */
public final class MainThreadScheduler {

    private static final ConcurrentLinkedQueue<Runnable> SERVER_QUEUE = new ConcurrentLinkedQueue<Runnable>();
    private static final ConcurrentLinkedQueue<Runnable> CLIENT_QUEUE = new ConcurrentLinkedQueue<Runnable>();

    private MainThreadScheduler() {
    }

    public static void scheduleServer(Runnable task) {
        if (task != null) {
            SERVER_QUEUE.add(task);
        }
    }

    public static void scheduleClient(Runnable task) {
        if (task != null) {
            CLIENT_QUEUE.add(task);
        }
    }

    private static void drainQueue(ConcurrentLinkedQueue<Runnable> queue, String sideName) {
        Runnable task;
        while ((task = queue.poll()) != null) {
            try {
                task.run();
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.error("Error running scheduled task on " + sideName + " thread", t);
            }
        }
    }

    public static class ServerTickHandler {

        @SubscribeEvent
        public void onServerTick(TickEvent.ServerTickEvent event) {
            if (event.phase == TickEvent.Phase.START) {
                drainQueue(SERVER_QUEUE, "server");
            }
        }
    }

    @SideOnly(Side.CLIENT)
    public static class ClientTickHandler {

        @SubscribeEvent
        public void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase == TickEvent.Phase.START) {
                drainQueue(CLIENT_QUEUE, "client");
            }
        }
    }
}
