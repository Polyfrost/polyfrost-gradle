package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.ErrorProneFlags;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.MethodTreeMatcher;
import com.google.errorprone.bugpatterns.BugChecker.VariableTreeMatcher;
import com.google.errorprone.fixes.SuggestedFix;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Symbol.ClassSymbol;
import com.sun.tools.javac.code.Symbol.MethodSymbol;
import com.sun.tools.javac.code.Symbol.VarSymbol;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import javax.lang.model.element.ElementKind;
import javax.tools.JavaFileObject;
import org.polyfrost.lint.annotations.AllowInjector;

@BugPattern(
        summary = "Members a mixin adds need @Unique and a <modid>$ prefix; injector handlers and interface"
                + " implementations need the prefix.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE,
        suppressionAnnotations = AllowInjector.MixinMemberPrefix.class)
public final class MixinMemberPrefix extends BugChecker implements MethodTreeMatcher, VariableTreeMatcher {
    private final Optional<String> modId;

    public MixinMemberPrefix() {
        this(ErrorProneFlags.empty());
    }

    public MixinMemberPrefix(ErrorProneFlags flags) {
        this.modId = PolyfrostFlags.modId(flags);
    }

    @Override
    public Description matchVariable(VariableTree tree, VisitorState state) {
        if (modId.isEmpty()) {
            return Description.NO_MATCH;
        }
        VarSymbol field = ASTHelpers.getSymbol(tree);
        if (field == null
                || field.getKind() != ElementKind.FIELD
                || MixinTrees.mixinOwner(field, state) == null
                || MixinTrees.hasAnnotation(tree, MixinNames.SHADOW)) {
            return Description.NO_MATCH;
        }
        return added(tree, field, "Fields", "fields", state);
    }

    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
        if (modId.isEmpty()) {
            return Description.NO_MATCH;
        }
        MethodSymbol method = ASTHelpers.getSymbol(tree);
        ClassSymbol mixin = MixinTrees.mixinOwner(method, state);
        if (mixin == null
                || method.isConstructor()
                || MixinTrees.hasAnnotation(tree, MixinNames.SHADOW)
                || MixinTrees.hasAnnotation(tree, MixinNames.OVERWRITE)
                || MixinTrees.hasAnnotation(tree, MixinNames.INTRINSIC)) {
            return Description.NO_MATCH;
        }
        String name = method.getSimpleName().toString();
        boolean prefixed = MixinTrees.hasPrefix(name, modId.get());
        String prefix = MixinTrees.prefix(modId.get());

        boolean accessor = MixinTrees.hasAnnotation(tree, MixinNames.ACCESSOR);
        if (accessor || MixinTrees.hasAnnotation(tree, MixinNames.INVOKER)) {
            if (prefixed) {
                return Description.NO_MATCH;
            }
            String example = accessor ? "@Accessor(\"fieldName\")" : "@Invoker(\"methodName\")";
            String message = "Accessors and invokers need the \"" + prefix + "\" prefix, or they clash with"
                    + " other mods' accessors on the same class. Rename it to " + prefix + bareName(name)
                    + " and name the target in the annotation, e.g. " + example + ".";
            return MixinTrees.softSeverity(buildDescription(tree).setMessage(message), this, state).build();
        }

        if (MixinTrees.isInjector(tree)) {
            if (prefixed) {
                return Description.NO_MATCH;
            }
            return buildDescription(tree)
                    .setMessage("Injector handlers need the \"" + prefix + "\" prefix, so crash reports and"
                            + " other mods can see which mod the code comes from. Rename it to " + prefix
                            + bareName(name) + ".")
                    .build();
        }

        Set<MethodSymbol> overridden = ASTHelpers.findSuperMethods(method, state.getTypes());
        if (!overridden.isEmpty()) {
            boolean ownInterface = overridden.stream()
                    .anyMatch(superMethod -> superMethod.owner.isInterface() && isOwn(superMethod.owner));
            if (!ownInterface || prefixed) {
                return Description.NO_MATCH;
            }
            String owners = overridden.stream()
                    .filter(superMethod -> superMethod.owner.isInterface() && isOwn(superMethod.owner))
                    .map(superMethod -> superMethod.owner.getSimpleName().toString())
                    .collect(Collectors.joining(", "));
            return buildDescription(tree)
                    .setMessage("Methods that implement an interface the mixin adds (" + owners + ") need the \""
                            + prefix + "\" prefix, or they clash with other mods that add the same name. Rename"
                            + " the interface method to " + prefix + bareName(name) + ". Do not add @Unique here.")
                    .build();
        }
        if (MixinTrees.hasAnnotation(tree, Override.class.getName())) {
            return Description.NO_MATCH;
        }
        return added(tree, method, "Methods", "methods", state);
    }

    private Description added(Tree tree, Symbol member, String kind, String kindLower, VisitorState state) {
        String name = member.getSimpleName().toString();
        String prefix = MixinTrees.prefix(modId.orElseThrow());
        boolean unique = MixinTrees.hasAnnotation(tree, MixinNames.UNIQUE);
        boolean prefixed = MixinTrees.hasPrefix(name, modId.orElseThrow())
                || (member instanceof VarSymbol field && field.isStatic() && field.getConstValue() != null);
        if (unique && prefixed) {
            return Description.NO_MATCH;
        }
        String message;
        if (!unique && !prefixed) {
            message = kind + " added by a mixin need @Unique and the \"" + prefix + "\" prefix, or they clash"
                    + " with the target class and other mods. Add @Unique and rename it to " + prefix
                    + bareName(name) + ".";
        } else if (!unique) {
            message = kind + " added by a mixin need @Unique, so Mixin can rename them if another mod adds the"
                    + " same name. Add @Unique.";
        } else {
            message = kind + " added by a mixin need the \"" + prefix + "\" prefix, so they never clash with "
                    + kindLower + " that other mods add. Rename it to " + prefix + bareName(name) + ".";
        }
        Description.Builder description = buildDescription(tree).setMessage(message);
        if (!unique) {
            description.addFix(SuggestedFix.builder()
                    .prefixWith(tree, "@Unique ")
                    .addImport(MixinNames.UNIQUE)
                    .build());
        }
        return description.build();
    }

    private boolean isOwn(Symbol type) {
        if (type instanceof ClassSymbol classSymbol
                && classSymbol.classfile != null
                && classSymbol.classfile.getKind() == JavaFileObject.Kind.SOURCE) {
            return true;
        }
        String id = modId.orElseThrow().toLowerCase(Locale.ROOT);
        String qualified = MixinTrees.qualifiedName(type);
        if (qualified == null) {
            return false;
        }
        for (String segment : qualified.split("\\.")) {
            if (segment.toLowerCase(Locale.ROOT).equals(id)) {
                return true;
            }
        }
        return false;
    }

    private static String bareName(String name) {
        int dollar = name.lastIndexOf('$');
        return dollar >= 0 && dollar < name.length() - 1 ? name.substring(dollar + 1) : name;
    }
}
