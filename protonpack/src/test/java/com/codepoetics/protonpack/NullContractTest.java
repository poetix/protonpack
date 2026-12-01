package com.codepoetics.protonpack;

import com.codepoetics.protonpack.functions.TriFunction;
import com.codepoetics.protonpack.maps.MapStream;
import com.codepoetics.protonpack.selectors.Selectors;
import com.codepoetics.protonpack.stateful.StateMachine;
import com.codepoetics.protonpack.stateful.StateMachines;
import com.codepoetics.protonpack.stateful.Transition;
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
import java.lang.reflect.Array;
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
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 * Pins down the null contract documented in the README: every public method rejects a null for each reference
 * parameter that is not {@code @Nullable}, eagerly, with an {@link NullPointerException} whose message is exactly
 * {@code "<parameterName> must not be null"}.
 *
 * <p>The types to check are discovered, not listed: every public type in a package that {@code module-info}
 * exports, read from the directory (or jar) the main classes were loaded from. Their public static methods and
 * constructors are all checked. Public instance methods need an instance to call them on, so every discovered type
 * that declares a public instance method with a reference parameter must have an entry in {@link #INSTANCES} or in
 * {@link #EXCLUDED}; a new public type without one fails {@link #everyTypeWithInstanceMethodsHasAnInstanceOrIsExcluded()}.
 *
 * <p>A parameter is nullable if its annotated type carries {@code @Nullable} (for arrays, on the array type itself)
 * or if it is a bare type variable with a {@code @Nullable} bound ({@code <T extends @Nullable Object>}).
 *
 * <p>Main classes are compiled with {@code -parameters} (see the root POM), so each message is checked against the
 * real parameter name. If the names are missing, every case fails rather than silently checking less.
 */
class NullContractTest {

    private static final String SUFFIX = " must not be null";

    /** Every public type of the module's exported packages, found from this class's code source. */
    private static final List<Class<?>> PUBLIC_TYPES = discoverPublicTypes(StreamUtils.class);

    /** Instances on which to call the public instance methods declared by each type. */
    private static final Map<Class<?>, Supplier<Object>> INSTANCES = instances();

    /**
     * Types that declare public instance methods with reference parameters but are deliberately not checked, each
     * with the reason. Empty at present; anything added here must say why.
     */
    private static final Map<Class<?>, String> EXCLUDED = Map.of();

    private static Map<Class<?>, Supplier<Object>> instances() {
        Map<Class<?>, Supplier<Object>> instances = new LinkedHashMap<>();
        instances.put(Streamable.class, () -> Streamable.of("a"));
        instances.put(Seq.class, () -> Seq.of("a"));
        instances.put(Seq.Empty.class, Seq::empty);
        instances.put(Seq.Cons.class, () -> Seq.of("a"));
        instances.put(Indexed.class, () -> Indexed.index(0, "a"));
        instances.put(MapStream.class, () -> MapStream.of("k", "v"));
        instances.put(TriFunction.class, () -> (TriFunction<Object, Object, Object, Object>) (a, b, c) -> a);
        instances.put(StateMachine.class, () -> StateMachines.windowingStateMachine(1, s -> s));
        instances.put(com.codepoetics.protonpack.stateful.StateMachineRunner.class,
                () -> StateMachines.windowingStateMachine(1, s -> s).runner());
        instances.put(com.codepoetics.protonpack.stateful.LastMatchingFinderStateMachine.class,
                () -> StateMachines.lastMatchingFinder(x -> true));
        instances.put(com.codepoetics.protonpack.stateful.SubsetCheckingStateMachine.class,
                () -> StateMachines.checkingSubset(Set.of("a")));
        instances.put(com.codepoetics.protonpack.stateful.TerminatingActionStateMachine.class,
                () -> StateMachines.terminatingForEach(x -> true));
        instances.put(com.codepoetics.protonpack.stateful.WindowingStateMachine.class,
                () -> StateMachines.windowingStateMachine(1, s -> s));
        instances.put(com.codepoetics.protonpack.stateful.TaggingStateMachine.class,
                () -> StateMachines.tagging("s", (s, t) -> s));
        instances.put(com.codepoetics.protonpack.stateful.ComposedStateMachine.class,
                () -> StateMachine.create(() -> "s", (s, i) -> Transition.to(s)));
        // ListSelector's only method is abstract; check it on the implementation the library supplies.
        instances.put(com.codepoetics.protonpack.selectors.ListSelector.class, Selectors::roundRobin);
        instances.put(com.codepoetics.protonpack.selectors.Selector.class, Selectors::roundRobin);
        return instances;
    }

    // ---------------------------------------------------------------- the checks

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
        assertThat("reflection found suspiciously few cases", tests.size(), greaterThan(100));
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
        assertThat("reflection found suspiciously few cases", tests.size(), greaterThan(30));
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
    void instanceAndExclusionListsOnlyNameDiscoveredTypes() {
        for (Class<?> type : INSTANCES.keySet()) {
            assertThat("INSTANCES names a type that discovery did not find", PUBLIC_TYPES, hasItem(type));
        }
        for (Class<?> type : EXCLUDED.keySet()) {
            assertThat("EXCLUDED names a type that discovery did not find", PUBLIC_TYPES, hasItem(type));
            assertThat("a type is both checked and excluded", INSTANCES.containsKey(type), is(false));
        }
    }

    @Test
    void discoveryFindsTheExportedTypes() {
        // Spot checks across packages, including a public type that the old hand-made lists missed.
        for (Class<?> type : List.of(StreamUtils.class, Seq.class, MapStream.class, TriFunction.class,
                com.codepoetics.protonpack.collectors.NonUniqueValueException.class,
                com.codepoetics.protonpack.selectors.Selector.class,
                com.codepoetics.protonpack.stateful.LastMatchingFinderStateMachine.class)) {
            assertThat(PUBLIC_TYPES, hasItem(type));
        }
        assertThat("package-private types are not API", PUBLIC_TYPES.stream().allMatch(t -> Modifier.isPublic(t.getModifiers())), is(true));
    }

    @Test
    void parameterNamesAreCompiledIn() throws Exception {
        Parameter[] params = StreamUtils.class.getMethod("zip", Stream.class, Stream.class, java.util.function.BiFunction.class).getParameters();
        assertThat("main classes must be compiled with -parameters", params[1].isNamePresent(), is(true));
        assertThat(params[1].getName(), is("rights"));
    }

    @Test
    void nullableDetectionRecognisesTheAnnotationForms() throws Exception {
        // Streamable.of(@Nullable Iterable) is nullable; Streamable.of(Collection) is not.
        assertThat(isNullable(Streamable.class.getMethod("of", Iterable.class).getAnnotatedParameterTypes()[0]), is(true));
        assertThat(isNullable(Streamable.class.getMethod("of", Collection.class).getAnnotatedParameterTypes()[0]), is(false));
        // int @Nullable [] on the array type itself.
        assertThat(isNullable(StreamUtils.class.getMethod("ofNullable", int[].class).getAnnotatedParameterTypes()[0]), is(true));
        // Bare <T extends @Nullable Object> accepts null; plain <T> does not.
        assertThat(isNullable(Indexed.class.getMethod("index", long.class, Object.class).getAnnotatedParameterTypes()[1]), is(true));
        assertThat(isNullable(StreamUtils.class.getMethod("unfold", Object.class, java.util.function.Function.class).getAnnotatedParameterTypes()[0]), is(false));
    }

    // ---------------------------------------------------------------- type discovery

    /**
     * Lists the public types (top-level, or members of public types) in the unqualified exports of the module whose
     * classes include {@code anchor}. It reads {@code module-info.class} and the package directories from wherever
     * {@code anchor} was loaded, so it sees the main classes only, whether the tests run on the module path or the
     * class path, and from a directory or a jar.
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
                for (Path file : files.sorted().collect(Collectors.toList())) {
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
        for (Method m : type.getDeclaredMethods()) {
            if (isCandidate(m) && !Modifier.isStatic(m.getModifiers())) {
                for (Class<?> p : m.getParameterTypes()) {
                    if (!p.isPrimitive()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- case generation

    private static Method[] sorted(Method[] methods) {
        Method[] copy = methods.clone();
        java.util.Arrays.sort(copy, Comparator.comparing(Method::toGenericString));
        return copy;
    }

    private static boolean isCandidate(Method m) {
        if (!Modifier.isPublic(m.getModifiers()) || m.isSynthetic() || m.isBridge()) {
            return false;
        }
        // Object overrides (notably the ones generated for records) take a legitimately
        // nullable Object by contract of Object.equals.
        return !(m.getName().equals("equals") && m.getParameterCount() == 1);
    }

    /**
     * The annotated parameter types of a method or constructor. For a record's canonical constructor these come
     * from the record components: on a Java 17 runtime, reflection gives an explicit compact constructor's
     * parameters their erased types, which hides a {@code T extends @Nullable Object} bound.
     */
    private static AnnotatedType[] annotatedParameterTypes(Executable method) {
        Class<?> owner = method.getDeclaringClass();
        if (method instanceof Constructor<?> && owner.isRecord()) {
            var components = owner.getRecordComponents();
            Class<?>[] componentTypes = Stream.of(components).map(c -> c.getType()).toArray(Class<?>[]::new);
            if (java.util.Arrays.equals(componentTypes, method.getParameterTypes())) {
                return Stream.of(components).map(c -> c.getAnnotatedType()).toArray(AnnotatedType[]::new);
            }
        }
        return method.getAnnotatedParameterTypes();
    }

    private static void addCases(List<DynamicTest> tests, Executable method, @Nullable Supplier<Object> instance) {
        AnnotatedType[] types = annotatedParameterTypes(method);
        Parameter[] params = method.getParameters();
        for (int i = 0; i < types.length; i++) {
            if (params[i].getType().isPrimitive() || isNullable(types[i])) {
                continue;
            }
            int index = i;
            String name = method.getDeclaringClass().getSimpleName() + "." + describe(method) + " param " + i
                    + " (" + params[i].getName() + ")";
            tests.add(DynamicTest.dynamicTest(name, () -> checkRejectsNull(method, params, index, instance)));
        }
    }

    private static String describe(Executable method) {
        StringBuilder sb = new StringBuilder(method instanceof Constructor ? "<init>" : method.getName()).append('(');
        Class<?>[] pts = method.getParameterTypes();
        for (int i = 0; i < pts.length; i++) {
            sb.append(i == 0 ? "" : ",").append(pts[i].getSimpleName());
        }
        return sb.append(')').toString();
    }

    static boolean isNullable(AnnotatedType type) {
        if (type.isAnnotationPresent(Nullable.class)) {
            return true;
        }
        if (type instanceof AnnotatedArrayType) {
            return false; // an annotation on the component type says nothing about the array itself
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
        assertThat("wrong exception for null " + params[nullIndex] + " of " + method + ": " + thrown, thrown, instanceOf(NullPointerException.class));
        assertThat("message for null " + params[nullIndex] + " of " + method, thrown.getMessage(), is(params[nullIndex].getName() + SUFFIX));
    }

    // ---------------------------------------------------------------- dummies

    /** The state of a windowing machine, whose type is package-private and so cannot be named here. */
    private static final Object WINDOW_STATE = StateMachines.windowingStateMachine(1, s -> s).getInitialState();

    private static Object dummy(Class<?> type, Executable owner) {
        if (type == int.class) return 1;
        if (type == long.class) return 1L;
        if (type == boolean.class) return true;
        if (type == double.class) return 1.0;
        if (type == Boolean.class) return Boolean.TRUE;
        if (type.isArray()) return Array.newInstance(type.getComponentType(), 0);
        if (type == Object.class || type == Comparable.class) return "x";
        if (type == Stream.class) return Stream.empty();
        if (type == List.class || type == Collection.class || type == Iterable.class) return List.of();
        if (type == Set.class) return Set.of();
        if (type == Map.class) return Map.of();
        if (type == Optional.class) return Optional.empty();
        if (type == Streamable.class) return Streamable.empty();
        if (type == Seq.class) return Seq.empty();
        if (type == MapStream.class) return MapStream.of(Map.of());
        if (type == Transition.class) return Transition.to("s");
        if (type == StateMachine.class) return StateMachines.windowingStateMachine(1, s -> s);
        if (type == WINDOW_STATE.getClass()) return WINDOW_STATE;
        if (type.isInterface()) {
            // Any other interface (functional interfaces, Comparator, Collector, Selector, ...)
            // gets a proxy that answers every call with null or a primitive zero.
            return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, NullContractTest::proxyCall);
        }
        return fail("no dummy value for parameter type " + type.getName() + " of " + owner
                + "; add one to NullContractTest.dummy so that new API cannot escape coverage");
    }

    private static @Nullable Object proxyCall(Object proxy, Method method, Object[] args) {
        Class<?> r = method.getReturnType();
        if (r == boolean.class) return false;
        if (r == int.class) return 0;
        if (r == long.class) return 0L;
        if (r == double.class) return 0.0;
        return null;
    }
}
