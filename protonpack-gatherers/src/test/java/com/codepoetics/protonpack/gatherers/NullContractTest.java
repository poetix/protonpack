package com.codepoetics.protonpack.gatherers;

import com.codepoetics.protonpack.stateful.StateMachine;
import com.codepoetics.protonpack.stateful.StateMachines;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.module.ModuleDescriptor;
import java.lang.reflect.AnnotatedArrayType;
import java.lang.reflect.AnnotatedType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.Proxy;
import java.lang.reflect.TypeVariable;
import java.net.URISyntaxException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Pins down the README null contract for this module: every public method rejects a null for each
 * non-{@code @Nullable} reference parameter, at call time, with an {@link NullPointerException} whose message is
 * exactly {@code "<parameterName> must not be null"}.
 *
 * <p>As in the {@code protonpack} module's test of the same name, the types are discovered from the packages that
 * {@code module-info} exports, read from wherever the main classes were loaded. Today that is one class,
 * {@link StreamGatherers}, with static methods only; a public type with instance methods would need an entry in
 * {@link #INSTANCES} or {@link #EXCLUDED}, or {@link #everyTypeWithInstanceMethodsHasAnInstanceOrIsExcluded()} fails.
 * Main classes are compiled with {@code -parameters}, so each message is checked against the real parameter name.
 */
class NullContractTest {

    private static final String SUFFIX = " must not be null";

    private static final List<Class<?>> PUBLIC_TYPES = discoverPublicTypes(StreamGatherers.class);

    /** Instances on which to call the public instance methods declared by each type. None are needed yet. */
    private static final Map<Class<?>, Supplier<Object>> INSTANCES = Map.of();

    /** Types with public instance methods that are deliberately not checked, each with the reason. None yet. */
    private static final Map<Class<?>, String> EXCLUDED = Map.of();

    @TestFactory
    Stream<DynamicTest> everyPublicStaticMethodAndConstructorRejectsNulls() {
        List<DynamicTest> tests = new ArrayList<>();
        for (Class<?> type : PUBLIC_TYPES) {
            for (Method m : sorted(type.getDeclaredMethods())) {
                if (isCandidate(m) && Modifier.isStatic(m.getModifiers())) {
                    addCases(tests, m, null);
                }
            }
            for (Constructor<?> c : type.getConstructors()) {
                addCases(tests, c, null);
            }
        }
        assertThat("reflection found suspiciously few cases", tests.size(), greaterThan(10));
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> everyPublicInstanceMethodRejectsNulls() {
        List<DynamicTest> tests = new ArrayList<>();
        INSTANCES.forEach((type, instance) -> {
            for (Method m : sorted(type.getDeclaredMethods())) {
                if (isCandidate(m) && !Modifier.isStatic(m.getModifiers())) {
                    addCases(tests, m, instance);
                }
            }
        });
        return tests.stream();
    }

    @Test
    void everyTypeWithInstanceMethodsHasAnInstanceOrIsExcluded() {
        List<String> uncovered = PUBLIC_TYPES.stream()
                .filter(NullContractTest::hasInstanceMethodWithReferenceParameter)
                .filter(type -> !INSTANCES.containsKey(type) && !EXCLUDED.containsKey(type))
                .map(Class::getName)
                .collect(Collectors.toList());
        assertThat("public types whose instance methods are not checked: add an instance to INSTANCES "
                + "or a reasoned entry to EXCLUDED", uncovered, is(empty()));
    }

    @Test
    void discoveryFindsTheExportedTypes() {
        assertThat(PUBLIC_TYPES, hasItem(StreamGatherers.class));
    }

    @Test
    void parameterNamesAreCompiledIn() throws Exception {
        Parameter[] params = StreamGatherers.class.getMethod("zipWith", Iterable.class, java.util.function.BiFunction.class).getParameters();
        assertThat("main classes must be compiled with -parameters", params[0].isNamePresent(), is(true));
        assertThat(params[0].getName(), is("other"));
    }

    /** A fixture for the nullable-detection test: StreamGatherers itself has no {@code @Nullable} parameter. */
    @SuppressWarnings("unused")
    private static <T extends @Nullable Object, U> void nullabilityFixture(
            @Nullable String nullable, String nonNull, int @Nullable [] nullableArray, @Nullable String[] nullableElements,
            T nullableVariable, U plainVariable) {
    }

    @Test
    void nullableDetectionRecognisesTheAnnotationForms() throws Exception {
        Method zipWith = StreamGatherers.class.getMethod("zipWith", Iterable.class, java.util.function.BiFunction.class);
        assertThat(isNullable(zipWith.getAnnotatedParameterTypes()[0]), is(false));

        AnnotatedType[] fixture = NullContractTest.class.getDeclaredMethod("nullabilityFixture",
                String.class, String.class, int[].class, String[].class, Object.class, Object.class).getAnnotatedParameterTypes();
        assertThat("@Nullable String", isNullable(fixture[0]), is(true));
        assertThat("String", isNullable(fixture[1]), is(false));
        assertThat("int @Nullable []", isNullable(fixture[2]), is(true));
        assertThat("@Nullable String[] (nullable elements, non-null array)", isNullable(fixture[3]), is(false));
        assertThat("T extends @Nullable Object", isNullable(fixture[4]), is(true));
        assertThat("plain U", isNullable(fixture[5]), is(false));
    }

    // ---------------------------------------------------------------- type discovery

    /**
     * Lists the public types (top-level, or members of public types) in the unqualified exports of the module whose
     * classes include {@code anchor}, reading {@code module-info.class} and the package directories from wherever
     * {@code anchor} was loaded (a directory or a jar).
     */
    static List<Class<?>> discoverPublicTypes(Class<?> anchor) {
        try {
            Path location = Path.of(anchor.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (Files.isDirectory(location)) {
                return discoverPublicTypes(anchor, location);
            }
            try (FileSystem jar = FileSystems.newFileSystem(location)) {
                return discoverPublicTypes(anchor, jar.getPath("/"));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<Class<?>> discoverPublicTypes(Class<?> anchor, Path root) throws IOException {
        ModuleDescriptor descriptor;
        try (InputStream in = Files.newInputStream(root.resolve("module-info.class"))) {
            descriptor = ModuleDescriptor.read(in);
        }
        Set<String> packages = descriptor.exports().stream()
                .filter(e -> !e.isQualified())
                .map(ModuleDescriptor.Exports::source)
                .collect(Collectors.toCollection(TreeSet::new));
        if (packages.isEmpty()) {
            throw new IllegalStateException("module " + descriptor.name() + " exports nothing");
        }
        List<Class<?>> types = new ArrayList<>();
        for (String pkg : packages) {
            try (Stream<Path> files = Files.list(root.resolve(pkg.replace('.', '/')))) {
                for (Path file : files.sorted().toList()) {
                    String fileName = file.getFileName().toString();
                    if (!fileName.endsWith(".class") || fileName.equals("package-info.class")) {
                        continue;
                    }
                    Class<?> type = load(pkg + "." + fileName.substring(0, fileName.length() - ".class".length()), anchor);
                    if (isApiType(type)) {
                        types.add(type);
                    }
                }
            }
        }
        return List.copyOf(types);
    }

    private static Class<?> load(String name, Class<?> anchor) {
        try {
            return Class.forName(name, false, anchor.getClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean isApiType(Class<?> type) {
        if (!Modifier.isPublic(type.getModifiers()) || type.isSynthetic() || type.isAnonymousClass() || type.isLocalClass()) {
            return false;
        }
        Class<?> enclosing = type.getDeclaringClass();
        return enclosing == null || isApiType(enclosing);
    }

    private static boolean hasInstanceMethodWithReferenceParameter(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods())
                .filter(m -> isCandidate(m) && !Modifier.isStatic(m.getModifiers()))
                .anyMatch(m -> Arrays.stream(m.getParameterTypes()).anyMatch(p -> !p.isPrimitive()));
    }

    // ---------------------------------------------------------------- case generation

    private static Method[] sorted(Method[] methods) {
        Method[] copy = methods.clone();
        Arrays.sort(copy, Comparator.comparing(Method::toGenericString));
        return copy;
    }

    private static boolean isCandidate(Method m) {
        if (!Modifier.isPublic(m.getModifiers()) || m.isSynthetic() || m.isBridge()) {
            return false;
        }
        return !(m.getName().equals("equals") && m.getParameterCount() == 1);
    }

    private static void addCases(List<DynamicTest> tests, Executable method, @Nullable Supplier<Object> instance) {
        AnnotatedType[] types = method.getAnnotatedParameterTypes();
        Parameter[] params = method.getParameters();
        for (int i = 0; i < types.length; i++) {
            if (params[i].getType().isPrimitive() || isNullable(types[i])) {
                continue;
            }
            int index = i;
            String name = method.getDeclaringClass().getSimpleName() + "." + method.getName() + "(" + signature(method)
                    + ") param " + i + " (" + params[i].getName() + ")";
            tests.add(DynamicTest.dynamicTest(name, () -> checkRejectsNull(method, params, index, instance)));
        }
    }

    private static String signature(Executable m) {
        StringBuilder sb = new StringBuilder();
        for (Class<?> t : m.getParameterTypes()) {
            sb.append(sb.isEmpty() ? "" : ",").append(t.getSimpleName());
        }
        return sb.toString();
    }

    private static boolean isNullable(AnnotatedType type) {
        if (type.isAnnotationPresent(Nullable.class)) {
            return true;
        }
        if (type instanceof AnnotatedArrayType) {
            return false;
        }
        if (type.getType() instanceof TypeVariable<?> variable) {
            for (AnnotatedType bound : variable.getAnnotatedBounds()) {
                if (bound.isAnnotationPresent(Nullable.class)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void checkRejectsNull(Executable method, Parameter[] params, int nullIndex, @Nullable Supplier<Object> instance) throws Exception {
        if (!params[nullIndex].isNamePresent()) {
            fail("no parameter names in " + method.getDeclaringClass().getName()
                    + "; main classes must be compiled with -parameters (see the root pom.xml)");
        }
        Object[] args = new Object[params.length];
        for (int i = 0; i < args.length; i++) {
            args[i] = i == nullIndex ? null : dummy(params[i].getType(), method);
        }
        Throwable thrown = null;
        try {
            if (method instanceof Method m) {
                m.invoke(instance == null ? null : instance.get(), args);
            } else {
                ((Constructor<?>) method).newInstance(args);
            }
        } catch (InvocationTargetException e) {
            thrown = e.getCause();
        }
        if (thrown == null) {
            fail("no exception for null " + params[nullIndex] + " of " + method);
        }
        assertThat("wrong exception for null " + params[nullIndex] + " of " + method, thrown, instanceOf(NullPointerException.class));
        assertThat("message for null " + params[nullIndex] + " of " + method, thrown.getMessage(), is(params[nullIndex].getName() + SUFFIX));
    }

    private static Object dummy(Class<?> type, Executable owner) {
        if (type == int.class) return 1;
        if (type == long.class) return 1L;
        if (type == boolean.class) return true;
        if (type == Stream.class) return Stream.empty();
        if (type == Iterable.class || type == List.class) return List.of();
        if (type == StateMachine.class) return StateMachines.windowingStateMachine(1, s -> s);
        if (type.isInterface()) {
            return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, m, a) -> {
                Class<?> r = m.getReturnType();
                return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : null;
            });
        }
        return fail("no dummy value for parameter type " + type.getName() + " of " + owner
                + "; add one to NullContractTest.dummy so that new API cannot escape coverage");
    }
}
