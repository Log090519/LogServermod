package kr.servermod.dev;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import kr.servermod.ServerMod;
import kr.servermod.dev.SelfTest.Report;
import net.minecraft.commands.CommandSourceStack;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * /selftest mixins — 서버에서 도는 믹스인(mixins.json 의 "mixins" · "server")이 <b>전부 실제로 대상 클래스에 들어갔는지</b>(10-22
 * "테스트를 최대한 엄격하게"). 시험이 건드리지 않는 믹스인(엔더맨 · 스폰 보호 등)도 본다 — 대상이 이름 문자열이라 틀려도 컴파일은 된다.
 *
 * <p>믹스인 클래스는 불러오면 안 돼서(Mixin 이 막는다) 바이트만 ASM 으로 읽는다: {@code @Mixin} 의 대상과 주입 메서드
 * (@Inject · @Redirect · @Modify… · @Wrap…) 이름을 뽑고, 대상 클래스를 불러 그 이름이 섞여 들어간 메서드가 있는지 본다
 * (Mixin 은 손잡이를 {@code handler$xx$이름} 처럼 이름을 감싸 넣는다). 접근자(@Accessor · @Invoker)는 대상이 그 인터페이스를
 * 갖는지. 클라이언트 믹스인은 서버에 없어서 미리보기 · 진짜 접속 시험이 본다.
 */
final class MixinAuditTest {

    private static final Set<String> INJECTORS = Set.of(
            "Lorg/spongepowered/asm/mixin/injection/Inject;",
            "Lorg/spongepowered/asm/mixin/injection/Redirect;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyArg;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyArgs;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyConstant;",
            "Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;",
            "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;",
            "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;",
            "Lcom/llamalad7/mixinextras/injector/v2/WrapWithCondition;",
            "Lcom/llamalad7/mixinextras/injector/WrapWithCondition;");
    private static final Set<String> ACCESSORS = Set.of(
            "Lorg/spongepowered/asm/mixin/gen/Accessor;",
            "Lorg/spongepowered/asm/mixin/gen/Invoker;");

    private MixinAuditTest() {
    }

    static int run(CommandSourceStack source) {

        Report report = new Report(source);
        ClassLoader loader = ServerMod.class.getClassLoader();
        JsonObject config;

        try (InputStream in = loader.getResourceAsStream("log_servermod.mixins.json")) {
            config = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            report.check("mixins.json 을 읽음 — " + e, false);
            return report.finish("믹스인");
        }

        String pkg = config.get("package").getAsString();
        List<String> names = new ArrayList<>();
        for (String side : List.of("mixins", "server")) {
            JsonArray list = config.has(side) ? config.getAsJsonArray(side) : new JsonArray();
            list.forEach(element -> names.add(element.getAsString()));
        }

        int checked = 0;
        for (String name : names) {
            String internal = (pkg + "." + name).replace('.', '/');
            ClassNode node = new ClassNode();
            try (InputStream in = loader.getResourceAsStream(internal + ".class")) {
                new ClassReader(in.readAllBytes()).accept(node, ClassReader.SKIP_CODE);
            } catch (Exception e) {
                report.check(name + ": 클래스 바이트를 읽음 — " + e, false);
                continue;
            }

            List<String> targets = targets(node);
            List<String> injected = new ArrayList<>();
            boolean accessor = false;
            for (MethodNode method : node.methods) {
                for (AnnotationNode annotation : annotations(method)) {
                    if (INJECTORS.contains(annotation.desc)) {
                        injected.add(method.name);
                    } else if (ACCESSORS.contains(annotation.desc)) {
                        accessor = true;
                    }
                }
            }

            for (String target : targets) {
                Class<?> type;
                try {
                    type = Class.forName(target, true, loader);
                } catch (Throwable e) {
                    report.check(name + " → " + target + ": 대상 클래스를 불러옴 — " + e, false);
                    continue;
                }
                if (accessor) {
                    String iface = pkg + "." + name;
                    boolean has = Arrays.stream(type.getInterfaces()).anyMatch(i -> i.getName().equals(iface));
                    if (!has) {
                        report.check(name + " → " + simple(target) + ": 접근자 인터페이스가 붙음", false);
                    }
                }
                List<String> missing = new ArrayList<>();
                for (String handler : injected) {
                    boolean found = false;
                    for (Method method : type.getDeclaredMethods()) {
                        if (method.getName().contains(handler)) {
                            found = true;
                            break;
                        }
                    }
                    if (!found) {
                        missing.add(handler);
                    }
                }
                if (!missing.isEmpty()) {
                    report.check(name + " → " + simple(target) + ": 주입이 안 들어감 " + missing, false);
                }
                checked++;
            }
        }

        report.check("서버 믹스인 " + names.size() + "개 · 대상 " + checked + "곳 — 주입 · 접근자가 전부 실제로 들어감",
                names.size() > 0 && checked >= names.size());
        return report.finish("믹스인");
    }

    private static List<String> targets(ClassNode node) {
        List<String> out = new ArrayList<>();
        List<AnnotationNode> all = new ArrayList<>();
        if (node.visibleAnnotations != null) {
            all.addAll(node.visibleAnnotations);
        }
        if (node.invisibleAnnotations != null) {
            all.addAll(node.invisibleAnnotations);
        }
        for (AnnotationNode annotation : all) {
            if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;") || annotation.values == null) {
                continue;
            }
            for (int i = 0; i < annotation.values.size(); i += 2) {
                String key = (String) annotation.values.get(i);
                Object value = annotation.values.get(i + 1);
                if (key.equals("value") && value instanceof List<?> types) {
                    types.forEach(type -> out.add(((Type) type).getClassName()));
                } else if (key.equals("targets") && value instanceof List<?> strings) {
                    strings.forEach(string -> out.add(((String) string).replace('/', '.')));
                }
            }
        }
        return out;
    }

    private static List<AnnotationNode> annotations(MethodNode method) {
        List<AnnotationNode> all = new ArrayList<>();
        if (method.visibleAnnotations != null) {
            all.addAll(method.visibleAnnotations);
        }
        if (method.invisibleAnnotations != null) {
            all.addAll(method.invisibleAnnotations);
        }
        return all;
    }

    private static String simple(String target) {
        return target.substring(target.lastIndexOf('.') + 1);
    }
}
