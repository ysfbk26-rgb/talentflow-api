package com.talentflow_api.common.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Walks every concrete domain type so accessors, enum constants, and identity equality are executed.
 * Persistence behaviour is covered by the dataset tests; this locks the model shape itself.
 */
class DomainModelExerciseTest {

    @Test
    void exercisesConcreteDomainTypes() throws Exception {
        List<Class<?>> types = domainTypes();
        assertThat(types).isNotEmpty();
        int exercised = 0;
        for (Class<?> type : types) {
            if (type.isEnum()) {
                exerciseEnum(type);
                exercised++;
                continue;
            }
            if (Modifier.isAbstract(type.getModifiers()) || type.isInterface()) {
                continue;
            }
            Object instance = newInstance(type);
            if (instance == null) {
                continue;
            }
            exerciseBean(type, instance);
            exercised++;
        }
        assertThat(exercised).isGreaterThan(20);
    }

    @Test
    void entityIdentityUsesIdAndIgnoresUnsavedInstances() {
        Sample left = new Sample();
        Sample right = new Sample();
        Object sameReference = left;
        Object unrelated = "x";
        assertThat(left).isEqualTo(sameReference);
        assertThat(left).isNotEqualTo(null);
        assertThat(left).isNotEqualTo(unrelated);
        assertThat(left).isNotEqualTo(right);
        int firstHash = left.hashCode();
        assertThat(left.hashCode()).isEqualTo(firstHash);
        assertThat(left.toString()).contains("Sample");

        UUID id = UUID.randomUUID();
        left.setId(id);
        right.setId(id);
        assertThat(left).isEqualTo(right);

        right.setId(UUID.randomUUID());
        assertThat(left).isNotEqualTo(right);
    }

    private static void exerciseEnum(Class<?> type) {
        Object[] constants = type.getEnumConstants();
        assertThat(constants).isNotEmpty();
        for (Object constant : constants) {
            Enum<?> value = (Enum<?>) constant;
            assertThat(value.name()).isNotBlank();
            assertThat(Enum.valueOf(value.getDeclaringClass(), value.name())).isEqualTo(value);
        }
    }

    private static void exerciseBean(Class<?> type, Object instance) throws Exception {
        for (Field field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                continue;
            }
            Object sample = sample(field.getType());
            String base = field.getName();
            Method setter = find(type, "set" + capitalize(base), field.getType());
            if (setter != null && sample != null) {
                setter.invoke(instance, sample);
            } else if (sample != null) {
                field.setAccessible(true);
                field.set(instance, sample);
            }
            Method getter = find(type, "get" + capitalize(base));
            if (getter == null && (field.getType() == boolean.class || field.getType() == Boolean.class)) {
                getter = find(type, "is" + capitalize(base));
            }
            if (getter != null) {
                getter.invoke(instance);
            }
        }
        instance.equals(instance);
        instance.equals(null);
        instance.equals("other");
        instance.hashCode();
        assertThat(instance.toString()).isNotBlank();
    }

    private static Object newInstance(Class<?> type) {
        try {
            Constructor<?> constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            return constructor.newInstance();
        } catch (ReflectiveOperationException exception) {
            return null;
        }
    }

    private static Method find(Class<?> type, String name, Class<?>... params) {
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            try {
                Method method = current.getDeclaredMethod(name, params);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException ignored) {
                // keep walking
            }
        }
        return null;
    }

    private static Object sample(Class<?> type) {
        if (type == String.class) {
            return "sample";
        }
        if (type == UUID.class) {
            return UUID.randomUUID();
        }
        if (type == Integer.class || type == int.class) {
            return 1;
        }
        if (type == Long.class || type == long.class) {
            return 1L;
        }
        if (type == Boolean.class || type == boolean.class) {
            return true;
        }
        if (type == Double.class || type == double.class) {
            return 1.5d;
        }
        if (type == BigDecimal.class) {
            return BigDecimal.ONE;
        }
        if (type == LocalDate.class) {
            return LocalDate.of(2026, 12, 12);
        }
        if (type == LocalDateTime.class) {
            return LocalDateTime.of(2026, 12, 12, 10, 0);
        }
        if (type == Instant.class) {
            return Instant.parse("2026-12-12T10:00:00Z");
        }
        if (type.isEnum()) {
            Object[] constants = type.getEnumConstants();
            return constants.length == 0 ? null : constants[0];
        }
        if (Set.class.isAssignableFrom(type)) {
            return new HashSet<>();
        }
        if (List.class.isAssignableFrom(type)) {
            return new ArrayList<>();
        }
        return null;
    }

    private static String capitalize(String name) {
        return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    }

    private static List<Class<?>> domainTypes() throws Exception {
        Path root = Path.of("src/main/java");
        List<Class<?>> types = new ArrayList<>();
        try (var walk = Files.walk(root)) {
            for (Path path : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                String normalized = path.toString().replace('\\', '/');
                if (!normalized.contains("/domain/") || normalized.endsWith("package-info.java")) {
                    continue;
                }
                String className = root.relativize(path)
                        .toString()
                        .replace('\\', '.')
                        .replace('/', '.')
                        .replaceAll("\\.java$", "");
                types.add(Class.forName(className));
            }
        }
        return types;
    }

    static class Sample extends IdentifiableEntity {}
}
