package kr.servermod.plotworld;

import com.mojang.serialization.MapCodec;
import kr.servermod.ServerMod;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;

import java.util.concurrent.CompletableFuture;

/**
 * 평지 + 도로. 층 쌓기는 바닐라 평지 생성기 그대로고, 다 쌓은 뒤 도로와 광장만 덧칠한다
 * ({@link PlotWorld#paint}).
 *
 * <p>차원 파일 {@code data/log_servermod/dimension/plot_world.json} 이 이 생성기를 이름으로 부른다.
 * 그래서 데이터팩이 읽히기 전(모드 초기화)에 등록해야 한다.
 */
public class PlotWorldGenerator extends FlatLevelSource {

    public static final MapCodec<PlotWorldGenerator> CODEC = FlatLevelGeneratorSettings.CODEC
            .fieldOf("settings")
            .xmap(PlotWorldGenerator::new, FlatLevelSource::settings);

    public PlotWorldGenerator(FlatLevelGeneratorSettings settings) {
        super(settings);
    }

    public static void register() {
        Registry.register(BuiltInRegistries.CHUNK_GENERATOR,
                Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "plot_world"), CODEC);
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random,
                                                        StructureManager structures, ChunkAccess chunk) {
        return super.fillFromNoise(blender, random, structures, chunk).thenApply(filled -> {
            PlotWorld.paint(filled);
            return filled;
        });
    }
}
