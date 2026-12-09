package com.easyrollback.forge1201.client;

import com.easyrollback.forge1201.EasyRollbackMod;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

public final class BackupThumbnailManager {

    public static final BackupThumbnailManager INSTANCE = new BackupThumbnailManager();
    private static final int THUMB_SIZE = 64;

    private final Map<String, ResourceLocation> textureCache = new HashMap<String, ResourceLocation>();
    private final Set<String> missingCache = new HashSet<String>();

    private boolean capturePending = false;
    private Runnable onCapturedCallback = null;
    private NativeImage lastCapturedImage = null;

    private BackupThumbnailManager() {
    }

    public void requestCapture(Runnable onCaptured) {
        this.capturePending = true;
        this.onCapturedCallback = onCaptured;
        if (this.lastCapturedImage != null) {
            this.lastCapturedImage.close();
            this.lastCapturedImage = null;
        }
    }

    @SubscribeEvent
    public void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !capturePending) {
            return;
        }
        capturePending = false;
        Runnable callback = onCapturedCallback;
        onCapturedCallback = null;

        try {
            lastCapturedImage = captureSquareThumbnail();
        } catch (Throwable t) {
            EasyRollbackMod.LOGGER.warn("Failed to capture world thumbnail", t);
            lastCapturedImage = null;
        }

        if (callback != null) {
            callback.run();
        }
    }

    public void bindPendingThumbnail(int dimensionId, String backupId) {
        if (lastCapturedImage == null || backupId == null || backupId.isEmpty()) {
            return;
        }
        NativeImage img = lastCapturedImage;
        lastCapturedImage = null;

        File pngFile = getThumbnailFile(dimensionId, backupId);
        File parent = pngFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try {
            img.writeToFile(pngFile);
        } catch (IOException e) {
            EasyRollbackMod.LOGGER.warn("Failed to save backup thumbnail: " + pngFile.getAbsolutePath(), e);
        }

        String key = cacheKey(dimensionId, backupId);
        missingCache.remove(key);
        registerTexture(key, img);
    }

    public ResourceLocation getThumbnail(int dimensionId, String backupId) {
        if (backupId == null || backupId.isEmpty()) {
            return null;
        }
        String key = cacheKey(dimensionId, backupId);
        ResourceLocation cached = textureCache.get(key);
        if (cached != null) {
            return cached;
        }
        if (missingCache.contains(key)) {
            return null;
        }

        File pngFile = getThumbnailFile(dimensionId, backupId);
        if (!pngFile.isFile()) {
            missingCache.add(key);
            return null;
        }

        try {
            FileInputStream in = new FileInputStream(pngFile);
            try {
                NativeImage img = NativeImage.read(in);
                return registerTexture(key, img);
            } finally {
                in.close();
            }
        } catch (IOException e) {
            EasyRollbackMod.LOGGER.warn("Failed to read backup thumbnail: " + pngFile.getAbsolutePath(), e);
        }
        missingCache.add(key);
        return null;
    }

    public void deleteLocalThumbnail(int dimensionId, String backupId) {
        if (backupId == null || backupId.isEmpty()) {
            return;
        }
        String key = cacheKey(dimensionId, backupId);
        textureCache.remove(key);
        missingCache.add(key);
        File pngFile = getThumbnailFile(dimensionId, backupId);
        if (pngFile.isFile()) {
            pngFile.delete();
        }
    }

    private ResourceLocation registerTexture(String key, NativeImage img) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getTextureManager() == null) {
            img.close();
            return null;
        }
        DynamicTexture dyn = new DynamicTexture(img);
        ResourceLocation loc = mc.getTextureManager().register("er_thumb_" + key.toLowerCase(), dyn);
        textureCache.put(key, loc);
        return loc;
    }

    private static File getThumbnailFile(int dimensionId, String backupId) {
        File mcDir = Minecraft.getInstance().gameDirectory;
        File dimDir = new File(new File(mcDir, "easyrollback_thumbs"), "dim_" + dimensionId);
        return new File(dimDir, backupId + ".png");
    }

    private static String cacheKey(int dimensionId, String backupId) {
        return dimensionId + "_" + backupId;
    }

    private static NativeImage captureSquareThumbnail() {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget fbo = mc.getMainRenderTarget();
        if (fbo == null || fbo.width <= 0 || fbo.height <= 0) {
            return null;
        }
        int width = fbo.width;
        int height = fbo.height;

        ByteBuffer buf = BufferUtils.createByteBuffer(width * height * 4);
        int prevTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int prevPackAlign = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        try {
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            RenderSystem.bindTexture(fbo.getColorTextureId());
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
        } finally {
            RenderSystem.bindTexture(prevTexture);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, prevPackAlign);
        }

        int cropSize = Math.min(width, height);
        int cropX = (width - cropSize) / 2;
        int cropY = (height - cropSize) / 2;

        NativeImage scaled = new NativeImage(THUMB_SIZE, THUMB_SIZE, false);
        for (int ty = 0; ty < THUMB_SIZE; ty++) {
            int sy = cropY + (ty * cropSize) / THUMB_SIZE;
            int glY = height - 1 - sy;
            for (int tx = 0; tx < THUMB_SIZE; tx++) {
                int sx = cropX + (tx * cropSize) / THUMB_SIZE;
                int offset = (glY * width + sx) * 4;
                int r = buf.get(offset) & 0xFF;
                int g = buf.get(offset + 1) & 0xFF;
                int b = buf.get(offset + 2) & 0xFF;
                int abgr = (0xFF << 24) | (b << 16) | (g << 8) | r;
                scaled.setPixelRGBA(tx, ty, abgr);
            }
        }
        return scaled;
    }
}
