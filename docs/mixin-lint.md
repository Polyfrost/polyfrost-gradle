# mixin-lint

The checks run inside Error Prone on every Java compile. Each check's default severity is set in its `@BugPattern` in `mixin-lint/src/main/java/org/polyfrost/lint/mixin/`. The summaries and fixes that `polyfrostRules` prints come from `mixin-lint/src/main/resources/org/polyfrost/lint/mixin/rules.json`.

| Check | Default | Why | Fix |
|---|---|---|---|
| `NoRedirect` | ERROR | `@Redirect` breaks other mods' injections into the same call, and only one mod can redirect it. | Use `@WrapOperation`, take an `Operation<...> original` parameter, and call `original.call(...)` where the original call should run. |
| `NoOverwrite` | ERROR | `@Overwrite` replaces the whole target method, so every other mod's injection into it fails or is lost. | Use `@WrapMethod` and call `original.call(...)`, or inject at the exact point you need to change. |
| `NoModifyConstant` | ERROR | `@ModifyConstant` does not chain with other mods that change the same value. | Use `@ModifyExpressionValue` with `@At(value = "CONSTANT", args = "intValue=5")`, moving ordinal and slice onto the `@At`. Error Prone suggests the rewrite for simple cases. |
| `CancellableInject` | ERROR / WARNING | Cancelling skips every later injection in the method. ERROR when it cancels at HEAD on every call, WARNING when it cancels further down. Cancelling at HEAD in some cases is fine. Covers `cancellable = true` and `@Cancellable`. | Use `@WrapOperation`, `@WrapWithCondition` or `@ModifyReturnValue` to skip or change a call or result. On a hot path, name the wrap handler `<modid>$inline$<name>`. |
| `ModifyArgs` | WARNING | `@ModifyArgs` allocates an `Args` array on every call and loses the argument types. | Use one `@ModifyArg` per argument, with `index = <position>`. |
| `MixinMemberPrefix` | ERROR | Added fields and methods need `@Unique` and a `<modid>$` prefix. Injector handlers and methods implementing an added interface need the prefix only. Accessors and invokers without the prefix are a WARNING. `@Shadow`, `@Overwrite`, `@Intrinsic` and constructors are skipped. Runs only with `-XepOpt:Polyfrost:ModId`. | Add `@Unique` (suggested fix) and rename to `<modid>$name`. For accessors and invokers, rename and name the target, e.g. `@Accessor("fieldName")`. |
| `OriginalCall` | ERROR | `@WrapOperation` handlers must call `original.call(...)` on at least one path, `@WrapMethod` handlers on every path that returns, and both at most once per path. A call inside a loop is a WARNING. The arguments have to fit the parameters in front of the `Operation`: `call` takes `Object...`, so a missing argument or an `int` for a `float` compiles and then throws when the handler runs. | To skip a method in some cases, use a cancellable `@Inject` at HEAD (see [Skipping a method](#skipping-a-method)). Otherwise call it once, store the result and reuse it, or move the calls into separate `if`/`else` branches. To skip a void call on purpose, use `@WrapWithCondition`. |
| `NamedLocalOnObfuscated` | ERROR | `@Local(name = ...)` and `@ModifyVariable(name = ...)` work in dev but fail silently in production below 26.1. Runs only with `-XepOpt:Polyfrost:McVersion`. | Use `ordinal = <n>`, or for a parameter of the enclosing method a trailing handler parameter or `argsOnly = true` for a parameter. |
| `MixinOverride` | WARNING | A mixin method that overrides a superclass method adds an override to the target, and two mods doing the same clash. | Mix into the parent's method and check `this instanceof Target` there. |
| `VanillaAccessor` | ERROR | `@Accessor` and `@Invoker` on a Minecraft class (`net.minecraft`, `com.mojang`) need a mixin where the class tweaker can open up the member. | Check for a public getter first, then add an `accessible` (plus `mutable` for a final field you assign) entry to `<modid>.ct` and use the member directly. Accessors stay for classes outside Minecraft. `accessible` on a private method also makes it final, so keep the invoker (suppressed, with that reason) when a subclass declares the same method. |
| `DuckInterface` | ERROR | A mixin on a Minecraft class adds an interface the class does not have at compile time, so callers cast to reach it. Skipped on NeoForge and Forge, which have no class tweaker interface injection (`-XepOpt:Polyfrost:Loader`). | Add `inject-interface <target> <interface>` (internal names, as the message prints them) to the class tweaker. The mixin keeps implementing the interface. Give each interface method a default body: javac only sees the class tweaker's interface on the class, not the mixin's implementation. Let it do nothing or return a harmless value where the caller can live with that. The class has the interface even when the mixin was skipped or failed to apply, so a body that throws crashes the game then. |
| `MixinClassModifiers` | ERROR | A mixin class is package-private and `abstract`: Mixin merges it into its target, so no other code can use or create it. Interface mixins (accessors and invokers) are skipped, because the target implements them from its own package and they have to be public. | Declare it as `abstract class` (suggested fix). If a mixin in another package extends it, keep it public with `@SuppressWarnings("MixinClassModifiers")` and a comment that says so. |
| `OwnCodeMixin` | ERROR | A mixin targets our own code: `org.polyfrost`, or the packages in `lint { noMixinPackages }` (`-XepOpt:Polyfrost:NoMixinPackages`), except those in `lint { allowMixinPackages }`. It breaks as soon as the class changes, and we can change the class instead. | Add an API, event, or setting to the targeted mod or library and use that. If that is not possible, add `@SuppressWarnings("OwnCodeMixin")` with a comment that says why. |
| `BrittleInjectionPoint` | ERROR | An injection point depends on the instructions around its target, so it breaks or silently moves when the target method changes: `INVOKE_ASSIGN`, `Shift.BEFORE` (one instruction too early, as a point is already before its target), `Shift.BY`, `FIELD` without an `opcode` (it matches both reads and writes), and `LocalCapture`. | Use `@ModifyExpressionValue` for a call's result, or match the assignment with an `@Expression` and `Shift.AFTER`. Remove `Shift.BEFORE`, target the instruction directly instead of `Shift.BY`, add the `opcode`, and use `@Local` instead of `LocalCapture`. |
| `InlineWrap` | ERROR | A handler named `<modid>$inline$<name>` must be one Polydium's OperationInliner can inline: a wrapped method call or method (not a field access or constructor), one `Operation` parameter, one `original.call(...)` outside any loop, and no other use of `original`. Otherwise it still allocates. Not suppressible. | Work out the arguments first and call `original.call(...)` once, or drop `$inline$` from the name. |
| `LocalArgument` | WARNING | `@Local` for a parameter of the enclosing method costs an allocation on `@WrapOperation`, because MixinExtras passes it through a `LocalRef`. The other injectors get it as a plain value. Caught for `argsOnly = true`, and for `ordinal`, `index` or a type that the target method's parameters on the compile classpath account for. `LocalRef` types are skipped. | Drop `@Local` and append the enclosing method's parameters, up to the one you need, at the end of the handler. |
| `AllowInjectorReason` | ERROR | `@AllowInjector.<Check>` needs a reason of at most 100 characters, and allocation is no reason for `@AllowInjector.CancellableInject`. | Name the one fact that rules out the safer option. For allocation, use an inline wrap. |
| `PreferKotlin` | ERROR | Java is only for mixins, classes that extend Mixin's own types (mixin config plugins, for example) and generated code. Runs on top-level classes. | Convert the class to Kotlin. If it has to be Java, add `@SuppressWarnings("PreferKotlin")` with a comment that says why, or list its package under `polyfrost { lint { javaPackages(...) } }`. |
| `KotlinObjectAccess` | ERROR | Java reaches a member of a Kotlin object through `INSTANCE` or `Companion` although it is static already (`@JvmStatic` or `@JvmField`), or although it belongs to this build and could be. | Call the static member on the class. If there is none yet, add `@JvmStatic` to it in Kotlin, or make a property a `const val` or give it `@JvmField`. |

The WARNING cases inside `CancellableInject`, `MixinMemberPrefix` and `OriginalCall` stay warnings even when the check is set to ERROR with `lint { error(...) }`.

The `<modid>$` prefix is the mod ID with every character that is not valid in a Java name replaced by `_`. The prefix match ignores case.

The mod plugin always passes both options, so `MixinMemberPrefix` and `NamedLocalOnObfuscated` always run in mods. Change a default with `polyfrost { lint { warn("ModifyArgs") } }`, or turn a check off with `disable(...)`.

## Skipping a method

To make a method do nothing, or something else, in some cases, cancel it at HEAD:

```java
@Mixin(Target.class)
abstract class TargetMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, order = 1100)
    private void polysprint$hide(CallbackInfo ci) {
        if (hidden) ci.cancel();
    }
}
```

HEAD injections run by `order` first (1000 by default), then in the order their mixins apply: lowest priority first, then mod ID. With `order = 1100`, those of other mods run before the cancel, whatever the mod order. A mixin `priority` above 1000 does much the same, but moves every injector in the class. A `@WrapMethod` that returns without `original.call(...)` skips them all, which breaks mods that read or reset state there. It is right for code around the whole method, such as a `try`/`finally`.

Keep the wrap, with `@AllowInjector.OriginalCall(reason = "...")`, when another mod changes state at HEAD and restores it at TAIL or RETURN. Raised moves the pose that way, for example. A cancel in between leaves the state changed, while a wrap skips both halves.

## Suppressing with @AllowInjector

`@SuppressWarnings` does not suppress mixin-lint checks, except `MixinClassModifiers`, `OwnCodeMixin`, `PreferKotlin`, and `KotlinObjectAccess`. Use the `@AllowInjector.<Check>` annotation for the one check you need to break. They come from `org.polyfrost.gradle:annotations`, which the plugin adds as `compileOnly`.

```java
import org.polyfrost.lint.annotations.AllowInjector;

@AllowInjector.Redirect(reason = "Other mods must not see this call")
@Redirect(method = "tick", at = @At(value = "INVOKE", target = "..."))
private void polysprint$skipTick(Foo foo) {
}
```

| Check | Annotation |
|---|---|
| `NoRedirect` | `@AllowInjector.Redirect` |
| `NoOverwrite` | `@AllowInjector.Overwrite` |
| `NoModifyConstant` | `@AllowInjector.ModifyConstant` |
| `CancellableInject` | `@AllowInjector.CancellableInject` |
| `ModifyArgs` | `@AllowInjector.ModifyArgs` |
| `MixinMemberPrefix` | `@AllowInjector.MixinMemberPrefix` |
| `OriginalCall` | `@AllowInjector.OriginalCall` |
| `NamedLocalOnObfuscated` | `@AllowInjector.NamedLocalOnObfuscated` |
| `MixinOverride` | `@AllowInjector.MixinOverride` |
| `VanillaAccessor` | `@AllowInjector.VanillaAccessor` |
| `DuckInterface` | `@AllowInjector.DuckInterface` (on the mixin class) |
| `LocalArgument` | `@AllowInjector.LocalArgument` |

- Each one turns off only its own check, on the method (or, for `MixinMemberPrefix`, the field) it marks. Only `DuckInterface` goes on a class. They have SOURCE retention.
- The `reason` says why the safer option does not work, in at most 100 characters. A blank or longer reason fails with `AllowInjectorReason`, which nothing suppresses.
- Allocation is no reason to cancel in the middle of a method instead of wrapping a call, and `AllowInjectorReason` rejects it. On a hot path, name the wrap handler `<modid>$inline$<name>` and call `original.call(...)` once: Polydium's OperationInliner then removes the `Operation` allocation, and `InlineWrap` checks that it can.
- `OriginalCall` already accepts one call in each branch of an `if`/`else` or `switch`. When a handler runs the original twice on purpose, such as for an extra draw pass, keep both calls and suppress the check. Calling the wrapped method directly for the second pass goes around other mods' wraps, so a mod that hides the armor would still get the extra pass.
- They do not suppress the standard Error Prone checks. Use `@SuppressWarnings("<Check>")` for those.
