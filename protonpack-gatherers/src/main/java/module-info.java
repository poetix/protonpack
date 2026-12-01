/**
 * Protonpack's stream operations as {@link java.util.stream.Gatherer}s.
 */
module com.codepoetics.protonpack.gatherers {
    requires transitive com.codepoetics.protonpack;
    requires static org.jspecify;

    exports com.codepoetics.protonpack.gatherers;
}
