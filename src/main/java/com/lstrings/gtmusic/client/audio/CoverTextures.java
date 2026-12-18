
package com.lstrings.gtmusic.client.audio;

import static com.lstrings.gtmusic.GTMusicMod.GTMUSIC_LOG;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.screen.viewport.GuiContext;
import com.cleanroommc.modularui.theme.WidgetTheme;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public final class CoverTextures {

    private static final int SIZE = 46;

    // Maps track hashes to their shared cover entries.
    private static final Map<String, Cover> COVERS = new HashMap<>();

    // Maps normalized file paths to unique cover entries.
    private static final Map<Path, Cover> PATH_COVERS = new HashMap<>();

    private static final class Cover {

        private CompletableFuture<BufferedImage> image;
        private ResourceLocation location;
        private DynamicTexture dynamicTexture;
        private IDrawable texture;
    }

    private CoverTextures() {}

    /**
     * @return cover drawable for the specified track hash.
     *         Fallbacks while loading or if no readable cover exists.
     */
    public static IDrawable get(String trackHash, IDrawable fallback) {

        if (trackHash == null || trackHash.isEmpty()) {
            return fallback;
        }

        // Reuse the track's cached cover entry.
        Cover cover = COVERS.computeIfAbsent(trackHash, CoverTextures::load);

        // Upload the image only once, on the client thread.
        if (cover.texture == null && cover.image.isDone()) {

            BufferedImage image = cover.image.join();

            if (image != null) {

                Minecraft mc = Minecraft.getMinecraft();

                cover.dynamicTexture = new DynamicTexture(image);

                cover.location = mc.getTextureManager()
                    .getDynamicTextureLocation("gtmusic_cover", cover.dynamicTexture);

                cover.texture = new DynamicCoverDrawable(cover.dynamicTexture);

                // Release decoded pixels after uploading.
                cover.image = CompletableFuture.completedFuture(null);
            }
        }

        return cover.texture != null ? cover.texture : fallback;
    }

    /**
     * Draws a DynamicTexture directly through its OpenGL texture ID.
     */
    private static final class DynamicCoverDrawable implements IDrawable {

        private final DynamicTexture texture;

        private DynamicCoverDrawable(DynamicTexture texture) {
            this.texture = texture;
        }

        @Override
        public void draw(GuiContext context, int x, int y, int width, int height, WidgetTheme widgetTheme) {

            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);

            GL11.glColor4f(1F, 1F, 1F, 1F);

            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture.getGlTextureId());

            Tessellator tessellator = Tessellator.instance;

            tessellator.startDrawingQuads();

            tessellator.addVertexWithUV(x, y + height, 0, 0, 1);

            tessellator.addVertexWithUV(x + width, y + height, 0, 1, 1);

            tessellator.addVertexWithUV(x + width, y, 0, 1, 0);

            tessellator.addVertexWithUV(x, y, 0, 0, 0);

            tessellator.draw();

            GL11.glDisable(GL11.GL_BLEND);
            GL11.glColor4f(1F, 1F, 1F, 1F);
        }
    }

    /**
     * Clears both caches and deletes each unique GPU texture once.
     * <p>
     * Must be called from the Minecraft client thread.
     */
    public static void clear() {

        Minecraft mc = Minecraft.getMinecraft();

        // Each unique path has exactly one Cover entry.
        for (Cover cover : PATH_COVERS.values()) {

            if (cover.location != null) {
                mc.getTextureManager()
                    .deleteTexture(cover.location);
            }
        }

        PATH_COVERS.clear();
        COVERS.clear();
    }

    /**
     * Resolves a track's cover path and reuses an existing path entry
     * whenever another track already references the same file.
     */
    private static Cover load(String trackHash) {

        MusicLibrary library = MusicLibrary.getInstance();

        Path path = library.resolveCoverFile(library.getTrackByHash(trackHash));

        if (path == null) {
            Cover emptyCover = new Cover();
            emptyCover.image = CompletableFuture.completedFuture(null);
            return emptyCover;
        }

        // Normalize paths so equivalent paths share one cache entry.
        Path normalizedPath = path.toAbsolutePath()
            .normalize();

        return PATH_COVERS.computeIfAbsent(normalizedPath, CoverTextures::loadPath);
    }

    /**
     * Starts asynchronous decoding for one unique cover file.
     */
    private static Cover loadPath(Path path) {

        Cover cover = new Cover();

        cover.image = CompletableFuture.supplyAsync(() -> read(path));

        return cover;
    }

    /**
     * Reads an image and fits it into a SIZE x SIZE square,
     * preserving its aspect ratio.
     */
    private static BufferedImage read(Path path) {

        try {

            GTMUSIC_LOG.info("Reading cover path: {}", path);

            BufferedImage source = ImageIO.read(path.toFile());

            if (source == null) {
                GTMUSIC_LOG.warn("Unsupported or invalid cover image: {}", path);
                return null;
            }

            double scale = (double) SIZE / Math.max(source.getWidth(), source.getHeight());

            int width = Math.max(1, (int) (source.getWidth() * scale));

            int height = Math.max(1, (int) (source.getHeight() * scale));

            BufferedImage square = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);

            Graphics2D graphics = square.createGraphics();

            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

            graphics.drawImage(source, (SIZE - width) / 2, (SIZE - height) / 2, width, height, null);

            graphics.dispose();

            return square;

        } catch (IOException | RuntimeException e) {

            GTMUSIC_LOG.error("Failed to read cover image: {}", path, e);

            return null;
        }
    }
}
