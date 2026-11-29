package io.github.treesitter.jtreesitter.mcflow;

import io.github.treesitter.jtreesitter.AbstractTreeSitterLanguage;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;

public final class TreeSitterMcflow extends AbstractTreeSitterLanguage {
    private static final TreeSitterMcflow INSTANCE = new TreeSitterMcflow();

    private TreeSitterMcflow() {}

    public static MemorySegment mcflow() {
        return INSTANCE.language();
    }

    public static MemorySegment mcflow(SymbolLookup lookup) {
        return INSTANCE.language(lookup);
    }

    @Override
    protected String libraryName() {
        return "tree-sitter-mcflow";
    }

    @Override
    protected String symbolName() {
        return "tree_sitter_mcflow";
    }
}
