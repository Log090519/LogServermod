package kr.servermod.pvp;

import com.mojang.serialization.MapCodec;
import kr.servermod.ServerMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * 대결장 트로피(10-24 사용자 — PVP 코인으로 사는 금 · 은 · 동, 부지에 놓아 자랑). 장식뿐이라 전투 · 경제와 상관없다.
 * 모양(받침 · 기둥 · 손잡이 달린 잔)은 셋이 같고 금속만 다르다 — 모델은 {@code tools/trophy/make.py}. 놓는 사람을 보고 선다.
 */
public final class TrophyBlock extends HorizontalDirectionalBlock {

    public static final MapCodec<TrophyBlock> CODEC = simpleCodec(TrophyBlock::new);

    /** 받침 · 기둥 · 잔(손잡이는 빼고 — 돌려 놓아도 같게). */
    private static final VoxelShape SHAPE = Shapes.or(Block.box(3, 0, 3, 13, 3.5, 13), Block.box(7, 3.5, 7, 9, 8, 9),
            Block.box(5, 7, 5, 11, 13, 11));

    public TrophyBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH));
    }

    @Override
    public MapCodec<? extends TrophyBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    // =========================
    // 등록 — 블록 · 아이템은 양쪽(클라이언트도) 다 해야 한다
    // =========================

    /** 상점 순서 그대로 — 동 · 은 · 금. */
    public enum Tier {
        BRONZE("bronze", "동 트로피", 100, ChatFormatting.GOLD),
        SILVER("silver", "은 트로피", 200, ChatFormatting.WHITE),
        GOLD("gold", "금 트로피", 400, ChatFormatting.YELLOW);

        private final String id;
        private final String displayName;
        private final int price;
        private final ChatFormatting color;
        private Block block;
        private Item item;

        Tier(String id, String displayName, int price, ChatFormatting color) {
            this.id = id;
            this.displayName = displayName;
            this.price = price;
            this.color = color;
        }

        public String displayName() {
            return displayName;
        }

        public int price() {
            return price;
        }

        public Block block() {
            return block;
        }

        public Item item() {
            return item;
        }
    }

    private static boolean registered;

    public static void init() {

        if (registered) {
            return;
        }
        registered = true;

        for (Tier tier : Tier.values()) {
            Identifier id = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "trophy_" + tier.id);
            ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, id);
            tier.block = Registry.register(BuiltInRegistries.BLOCK, blockKey, new TrophyBlock(BlockBehaviour.Properties.of()
                    .setId(blockKey).strength(1.0F).sound(SoundType.METAL).noOcclusion()));

            ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id);
            tier.item = Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(tier.block, new Item.Properties()
                    .setId(itemKey).useBlockDescriptionPrefix()
                    .component(DataComponents.ITEM_NAME, Component.literal(tier.displayName).withStyle(tier.color))
                    .component(DataComponents.LORE, new ItemLore(List.of(
                            Component.literal("대결장 상점에서 산 트로피입니다.").withStyle(style -> style
                                    .withColor(ChatFormatting.GRAY).withItalic(false)),
                            Component.literal("집에 놓아 자랑합니다.").withStyle(style -> style
                                    .withColor(ChatFormatting.GRAY).withItalic(false)))))));
        }
    }
}
