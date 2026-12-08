package com.extantape.waycave;

import java.util.List;
import java.util.Random;
import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

/**
 * The ground of a flat world made with Waycave's generator (owner, 2026-12-07: "only dirt all the way down to bedrock").
 * Bedrock at the bottom of the world, dirt above it and grass on top, at the same heights as Minecraft's own classic
 * flat world, so a new flat world lines up with the old ones. Nothing else: no caves, no trees, no lakes, no structures
 * and no animals made with the ground. Every block above the bedrock can be broken.
 *
 * <p>Make a world with it through Multiverse: {@code mv create <name> normal --generator Waycave}.
 */
final class FlatGround extends ChunkGenerator {
    /** Blocks of ground above the bedrock layer: two of dirt, then grass, as in the classic flat world. */
    static final int GROUND = 3;

    /** What sits at height y in a world whose lowest block is minY: bedrock, dirt, grass, or air above the ground. */
    static Material layerAt(int y, int minY) {
        if (y == minY) return Material.BEDROCK;
        if (y < minY + GROUND) return y > minY ? Material.DIRT : Material.AIR;
        if (y == minY + GROUND) return Material.GRASS_BLOCK;
        return Material.AIR;
    }

    /** The highest solid block's height, so spawn and heightmaps agree with the ground. */
    static int surface(int minY) {
        return minY + GROUND;
    }

    @Override
    public void generateNoise(WorldInfo world, Random random, int chunkX, int chunkZ, ChunkData data) {
        int minY = world.getMinHeight();
        for (int y = minY; y <= surface(minY); y++) {
            Material m = layerAt(y, minY);
            data.setRegion(0, y, 0, 16, y + 1, 16, m);
        }
    }

    @Override
    public int getBaseHeight(WorldInfo world, Random random, int x, int z, HeightMap heightMap) {
        return surface(world.getMinHeight()) + 1;
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(WorldInfo world) {
        return new BiomeProvider() {
            @Override
            public Biome getBiome(WorldInfo w, int x, int y, int z) {
                return Biome.PLAINS;
            }

            @Override
            public List<Biome> getBiomes(WorldInfo w) {
                return List.of(Biome.PLAINS);
            }
        };
    }

    @Override public boolean shouldGenerateNoise() { return false; }
    @Override public boolean shouldGenerateSurface() { return false; }
    @Override public boolean shouldGenerateCaves() { return false; }
    @Override public boolean shouldGenerateDecorations() { return false; }
    @Override public boolean shouldGenerateMobs() { return false; }
    @Override public boolean shouldGenerateStructures() { return false; }
}
