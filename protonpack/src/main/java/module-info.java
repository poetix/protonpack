/**
 * Stream utilities: zipping, windowing, aggregation, interleaving, stateful traversal and more.
 */
module com.codepoetics.protonpack {
    requires static transitive org.jspecify;

    exports com.codepoetics.protonpack;
    exports com.codepoetics.protonpack.collectors;
    exports com.codepoetics.protonpack.comparators;
    exports com.codepoetics.protonpack.functions;
    exports com.codepoetics.protonpack.maps;
    exports com.codepoetics.protonpack.selectors;
    exports com.codepoetics.protonpack.stateful;
}
