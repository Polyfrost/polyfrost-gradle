package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.MethodTreeMatcher;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.google.errorprone.util.MoreAnnotations;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.VariableTree;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Symbol.ClassSymbol;
import com.sun.tools.javac.code.Symbol.MethodSymbol;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.code.TypeTag;
import com.sun.tools.javac.code.Types;
import java.util.ArrayList;
import java.util.List;
import javax.lang.model.element.AnnotationMirror;
import org.jspecify.annotations.Nullable;
import org.polyfrost.lint.annotations.AllowInjector;
import org.polyfrost.lint.mixin.MixinTrees.MixinTarget;

@BugPattern(
        summary = "@WrapOperation takes the enclosing method's parameters after its own, so @Local for one only adds"
                + " an allocation.",
        severity = SeverityLevel.WARNING,
        linkType = LinkType.NONE,
        suppressionAnnotations = AllowInjector.LocalArgument.class)
public final class LocalArgument extends BugChecker implements MethodTreeMatcher {
    static final String MESSAGE = "This @Local captures a parameter of the enclosing method, which costs an extra"
            + " allocation on every call. @WrapOperation handlers can take the enclosing method's parameters after their own:"
            + " drop @Local and append the parameters up to this one at the end of the handler.";

    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
        AnnotationTree injector = null;
        for (AnnotationTree annotation : tree.getModifiers().getAnnotations()) {
            // MixinExtras passes a @Local to these through a LocalRef, and to the other injectors as a plain value
            if (MixinNames.WRAP_OPERATION.equals(MixinTrees.annotationName(annotation))) {
                injector = annotation;
            }
        }
        ClassSymbol mixin = MixinTrees.mixinOwner(ASTHelpers.getSymbol(tree), state);
        if (injector == null || mixin == null) {
            return Description.NO_MATCH;
        }
        List<MethodSymbol> targets = null;
        for (VariableTree parameter : tree.getParameters()) {
            AnnotationTree local = MixinTrees.annotation(parameter, MixinNames.LOCAL);
            Type type = ASTHelpers.getSymbol(parameter).type;
            if (local == null || isLocalRef(type)) {
                continue;
            }
            AnnotationMirror mirror = ASTHelpers.getAnnotationMirror(local);
            boolean argument = MoreAnnotations.getBooleanValue(mirror, "argsOnly").orElse(false);
            if (!argument) {
                if (targets == null) {
                    targets = targetMethods(mixin, ASTHelpers.getAnnotationMirror(injector), state);
                }
                argument = capturesArgument(mirror, type, targets, state.getTypes());
            }
            if (argument) {
                state.reportMatch(buildDescription(local).setMessage(MESSAGE).build());
            }
        }
        return Description.NO_MATCH;
    }

    private static boolean isLocalRef(Type type) {
        String name = MixinTrees.qualifiedName(type.tsym);
        return name != null && name.startsWith(MixinNames.LOCAL_REF_PACKAGE + ".");
    }

    /**
     * The methods the injector can target, or an empty list when any of them cannot be found on the classpath.
     */
    private static List<MethodSymbol> targetMethods(ClassSymbol mixin, AnnotationMirror injector, VisitorState state) {
        List<MethodSymbol> methods = new ArrayList<>();
        List<String> selectors = MoreAnnotations.getStrings(injector, "method");
        for (MixinTarget target : MixinTrees.targets(mixin, state)) {
            for (String selector : selectors) {
                String name = methodName(selector);
                if (target.symbol() == null || name == null) {
                    return List.of();
                }
                int before = methods.size();
                for (Symbol member : target.symbol().members().getSymbolsByName(state.getName(name))) {
                    if (member instanceof MethodSymbol method) {
                        methods.add(method);
                    }
                }
                if (methods.size() == before) {
                    return List.of();
                }
            }
        }
        return methods;
    }

    private static @Nullable String methodName(String selector) {
        String name = selector;
        int owner = name.indexOf(';');
        if (name.startsWith("L") && owner > 0) {
            name = name.substring(owner + 1);
        }
        for (char end : new char[] {'(', ':'}) {
            int index = name.indexOf(end);
            if (index >= 0) {
                name = name.substring(0, index);
            }
        }
        return name.isEmpty() || name.contains("*") || name.contains("/") ? null : name;
    }

    private static boolean capturesArgument(AnnotationMirror local, Type type, List<MethodSymbol> targets, Types types) {
        if (targets.isEmpty() || !MoreAnnotations.getStrings(local, "name").isEmpty()) {
            return false;
        }
        int index = MoreAnnotations.getValue(local, "index").flatMap(MoreAnnotations::asIntegerValue).orElse(-1);
        int ordinal = MoreAnnotations.getValue(local, "ordinal").flatMap(MoreAnnotations::asIntegerValue).orElse(-1);
        Type erased = types.erasure(type);
        for (MethodSymbol target : targets) {
            List<Type> parameters = target.type.getParameterTypes();
            boolean argument;
            if (index >= 0) {
                int slot = target.isStatic() ? 0 : 1;
                int end = slot;
                for (Type parameter : parameters) {
                    end += parameter.hasTag(TypeTag.LONG) || parameter.hasTag(TypeTag.DOUBLE) ? 2 : 1;
                }
                argument = index >= slot && index < end;
            } else {
                long matching = parameters.stream()
                        .filter(parameter -> types.isSameType(types.erasure(parameter), erased))
                        .count();
                argument = ordinal >= 0 ? ordinal < matching : matching > 0;
            }
            if (!argument) {
                return false;
            }
        }
        return true;
    }
}
