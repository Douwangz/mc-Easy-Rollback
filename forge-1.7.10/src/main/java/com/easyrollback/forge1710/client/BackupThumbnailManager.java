package com.easyrollback.forge1710.client;

import com.easyrollback.forge1710.EasyRollbackMod;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * Captures clean world-view thumbnails (without GUI overlays) on {@link RenderWorldLastEvent},
 * persists them as 64x64 PNGs under {@code <mcDataDir>/easyrollback_thumbs/}, and caches
 * {@link ResourceLocation} textures for rendering in {@link GuiRollbackPanel}.
 */
@SideOnly(Side.CLIENT)
public final class BackupThumbnailManager {

    public static final BackupThumbnailManager INSTANCE = new BackupThumbnailManager();
    private static final int THUMB_SIZE = 64;

    private final Map<String, ResourceLocation> textureCache = new HashMap<String, ResourceLocation>();
    private final Set<String> missingCache = new HashSet<String>();

    private boolean capturePending = false;
    private Runnable onCapturedCallback = null;
    private BufferedImage lastCapturedImage = null;

    private BackupThumbnailManager() {
    }

    public void requestCapture(Runnable onCaptured) {
        this.capturePending = true;
        this.onCapturedCallback = onCaptured;
        this.lastCapturedImage = null;
    }

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        if (!capturePending) {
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
        BufferedImage img = lastCapturedImage;
        lastCapturedImage = null;

        File pngFile = getThumbnailFile(dimensionId, backupId);
        File parent = pngFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try {
            ImageIO.write(img, "png", pngFile);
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
            BufferedImage img = ImageIO.read(pngFile);
            if (img != null) {
                return registerTexture(key, img);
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

    private ResourceLocation registerTexture(String key, BufferedImage img) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.getTextureManager() == null) {
            return null;
        }
        DynamicTexture dyn = new DynamicTexture(img);
        ResourceLocation loc = mc.getTextureManager().getDynamicTextureLocation("er_thumb_" + key, dyn);
        textureCache.put(key, loc);
        return loc;
    }

    private static File getThumbnailFile(int dimensionId, String backupId) {
        File mcDir = Minecraft.getMinecraft().mcDataDir;
        File dimDir = new File(new File(mcDir, "easyrollback_thumbs"), "dim_" + dimensionId);
        return new File(dimDir, backupId + ".png");
    }

    private static String cacheKey(int dimensionId, String backupId) {
        return dimensionId + "_" + backupId;
    }

    private static BufferedImage captureSquareThumbnail() {
        Minecraft mc = Minecraft.getMinecraft();
        boolean useFbo = OpenGlHelper.isFramebufferEnabled() && mc.getFramebuffer() != null;
        Framebuffer fbo = useFbo ? mc.getFramebuffer() : null;

        int width = useFbo ? fbo.framebufferTextureWidth : mc.displayWidth;
        int height = useFbo ? fbo.framebufferTextureHeight : mc.displayHeight;
        if (width <= 0 || height <= 0) {
            return null;
        }

        IntBuffer pixelBuf = BufferUtils.createIntBuffer(width * height);
        int[] pixels = new int[width * height];

        int prevTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int prevPackAlign = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        int prevUnpackAlign = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        try {
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
            if (useFbo) {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, fbo.framebufferTexture);
                GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixelBuf);
            } else {
                GL11.glReadPixels(0, 0, width, height, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixelBuf);
            }
            pixelBuf.get(pixels);
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTexture);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, prevPackAlign);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, prevUnpackAlign);
        }

        BufferedImage full = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            int srcRow = (height - 1 - y) * width;
            for (int x = 0; x < width; x++) {
                full.setRGB(x, y, pixels[srcRow + x]);
            }
        }

        int cropSize = Math.min(width, height);
        int cropX = (width - cropSize) / 2;
        int cropY = (height - cropSize) / 2;
        BufferedImage square = full.getSubimage(cropX, cropY, cropSize, cropSize);

        BufferedImage scaled = new BufferedImage(THUMB_SIZE, THUMB_SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scaled.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(square, 0, 0, THUMB_SIZE, THUMB_SIZE, null);
        } finally {
            g.dispose();
        }
        return scaled;
    }
}
