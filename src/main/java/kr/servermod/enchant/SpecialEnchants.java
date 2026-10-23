package kr.servermod.enchant;

import kr.servermod.StartupLog;
import kr.servermod.ServerMod;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.util.EnumMap;
import java.util.Map;

/**
 * 등록된 특별 인챈트를 코드에서 읽고 쓰는 창구.
 *
 * <p>인챈트는 데이터팩 레지스트리라서 서버가 뜬 뒤에야 조회할 수 있다. 서버 시작 시
 * {@link Holder} 를 한 번만 찾아두고, 이후에는 그걸 재사용한다.
 *
 * <p>레거시 {@code SpecialEnchantUtil} 대응인데, PDC 를 뒤지는 대신 바닐라 인챈트
 * 컴포넌트를 읽는다. 그래서 툴팁·로마숫자·발광·모루 처리를 전부 바닐라가 해준다.
 */
public final class SpecialEnchants {

    private final Map<SpecialEnchant, Holder<Enchantment>> holders =
            new EnumMap<>(SpecialEnchant.class);

    private SpecialEnchants() {
    }

    /**
     * 데이터팩에서 인챈트를 찾아 묶는다.
     * 하나라도 없으면(= JSON 이 빠졌거나 깨졌으면) 그 인챈트만 비워두고 계속 간다.
     */
    public static SpecialEnchants load(MinecraftServer server) {

        SpecialEnchants enchants = new SpecialEnchants();

        Registry<Enchantment> registry = server.registryAccess()
                .lookupOrThrow(Registries.ENCHANTMENT);

        int missing = 0;

        for (SpecialEnchant enchant : SpecialEnchant.values()) {

            var holder = registry.get(enchant.key());

            if (holder.isEmpty()) {
                ServerMod.LOGGER.error("특별 인챈트를 찾을 수 없습니다: {}", enchant.key().identifier());
                missing++;
                continue;
            }

            enchants.holders.put(enchant, holder.get());
        }

        if (missing == 0) {
            StartupLog.add("특별 인챈트", enchants.holders.size() + "종");
        }

        return enchants;
    }

    /**
     * 레지스트리 없이 스택에 붙은 인챈트만 보고 판정한다.
     *
     * 클라이언트에서도 쓸 수 있다는 게 핵심이다. 채굴 속도는 클라이언트가 균열
     * 애니메이션을 그리려고 같은 계산을 하는데, 서버 쪽 값만 바꾸면 화면과 실제가
     * 어긋난다(레거시에서 실제로 겪은 증상). 클라이언트에는 모드가 있어도 인챈트
     * 레지스트리 조회를 안 해뒀으므로, 여기서는 붙어 있는 Holder 의 키를 직접 본다.
     */
    public static int levelOnStack(ItemStack stack, SpecialEnchant enchant) {

        if (stack == null || stack.isEmpty()) {
            return 0;
        }

        for (var entry : stack.getEnchantments().entrySet()) {
            if (entry.getKey().is(enchant.key())) {
                return entry.getIntValue();
            }
        }

        return 0;
    }

    public Holder<Enchantment> holder(SpecialEnchant enchant) {
        return holders.get(enchant);
    }

    // =========================
    // 읽기
    // =========================

    /** 붙어 있지 않으면 0. */
    public int level(ItemStack stack, SpecialEnchant enchant) {

        Holder<Enchantment> holder = holders.get(enchant);

        if (holder == null || stack == null || stack.isEmpty()) {
            return 0;
        }

        return EnchantmentHelper.getItemEnchantmentLevel(holder, stack);
    }

    public boolean has(ItemStack stack, SpecialEnchant enchant) {
        return level(stack, enchant) > 0;
    }

    /** 이 아이템에 붙어 있는 특별 인챈트. 없으면 null. (한 번에 하나만 붙는다) */
    public SpecialEnchant current(ItemStack stack) {

        for (SpecialEnchant enchant : SpecialEnchant.values()) {
            if (has(stack, enchant)) {
                return enchant;
            }
        }

        return null;
    }

    // =========================
    // 쓰기
    // =========================

    /**
     * 특별 인챈트를 붙인다. 기존에 붙어 있던 특별 인챈트는 전부 지운다(중첩 방지).
     * 바닐라 인챈트(날카로움 등)는 건드리지 않는다.
     */
    public void apply(ItemStack stack, SpecialEnchant enchant, int level) {

        Holder<Enchantment> holder = holders.get(enchant);

        if (holder == null) {
            ServerMod.LOGGER.error("등록되지 않은 특별 인챈트를 붙이려 했습니다: {}", enchant.id());
            return;
        }

        EnchantmentHelper.updateEnchantments(stack, mutable -> {

            for (Holder<Enchantment> existing : holders.values()) {
                mutable.set(existing, 0);
            }

            mutable.set(holder, level);
        });
    }
}
