package org.polyfrost.lint.mixin;

import com.google.errorprone.BugCheckerRefactoringTestHelper;
import com.google.errorprone.CompilationTestHelper;
import org.junit.jupiter.api.Test;

class KotlinObjectAccessTest {
    private static final String[] METADATA = """
            package kotlin;
            public @interface Metadata {}
            """.split("\n");

    // what the Kotlin compiler makes of an object with a normal and a @JvmStatic function
    private static final String[] OBJECT = """
            package test;
            @kotlin.Metadata
            public final class Util extends Base implements Runnable {
              public static final Util INSTANCE = new Util();
              public static final int LIMIT = 1;
              private Util() {}
              public int plain() { return 1; }
              public int getSize() { return 1; }
              public static int ready() { return 1; }
              @Override public void run() {}
            }
            """.split("\n");

    private static final String[] BASE = """
            package test;
            public class Base {
              public void inherited() {}
            }
            """.split("\n");

    private static final String[] COMPANION = """
            package test;
            @kotlin.Metadata
            public class Config {
              public static final Companion Companion = new Companion();
              public static int ready(int a) { return a; }
              @kotlin.Metadata
              public static final class Companion {
                public int plain() { return 1; }
                public int ready(int a) { return a; }
                public int ready(String a) { return 1; }
              }
            }
            """.split("\n");

    private final CompilationTestHelper helper = CompilationTestHelper.newInstance(KotlinObjectAccess.class, getClass())
            .addSourceLines("kotlin/Metadata.java", METADATA)
            .addSourceLines("test/Base.java", BASE)
            .addSourceLines("test/Util.java", OBJECT)
            .addSourceLines("test/Config.java", COMPANION);

    @Test
    void asksForJvmStatic() {
        helper.addSourceLines("test/Use.java", """
                package test;
                import java.util.function.IntSupplier;
                class Use {
                  // BUG: Diagnostic contains: Add @JvmStatic to Util.plain and use Util.plain here
                  int a = Util.INSTANCE.plain();
                  // BUG: Diagnostic contains: Add @JvmStatic to Util.size and use Util.getSize here
                  int b = test.Util.INSTANCE.getSize();
                  // BUG: Diagnostic contains: Add @JvmStatic to Config.Companion.plain and use Config.plain here
                  int c = Config.Companion.plain();
                  // BUG: Diagnostic contains: Add @JvmStatic to Util.plain and use Util.plain here
                  IntSupplier d = Util.INSTANCE::plain;
                  // BUG: Diagnostic contains: Add @JvmStatic to Config.Companion.ready
                  int e = Config.Companion.ready("a");
                }
                """.split("\n"))
                .doTest();
    }

    @Test
    void flagsAccessThatIsStaticAlready() {
        helper.addSourceLines("test/Use.java", """
                package test;
                class Use {
                  // BUG: Diagnostic contains: Use Util.ready, ready is static already
                  int a = Util.INSTANCE.ready();
                  // BUG: Diagnostic contains: Use Util.LIMIT, LIMIT is static already
                  int b = Util.INSTANCE.LIMIT;
                  // BUG: Diagnostic contains: Use Config.ready, ready is static already
                  int c = Config.Companion.ready(1);
                }
                """.split("\n"))
                .doTest();
    }

    @Test
    void allowsWhatCannotBeStatic() {
        helper.addSourceLines("test/Single.java", """
                package test;
                public final class Single {
                  public static final Single INSTANCE = new Single();
                  public void run() {}
                }
                """.split("\n"))
                .addSourceLines("test/Use.java", """
                package test;
                class Use {
                  Runnable value = Util.INSTANCE;
                  void a() {
                    Util.INSTANCE.run();
                    Util.INSTANCE.inherited();
                    Util.INSTANCE.hashCode();
                    Util.ready();
                    Single.INSTANCE.run();
                  }
                  @SuppressWarnings("KotlinObjectAccess") // shows that it can be suppressed
                  int b() {
                    return Util.INSTANCE.plain();
                  }
                }
                """.split("\n"))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void fixesAccessThatIsStaticAlready() {
        BugCheckerRefactoringTestHelper.newInstance(KotlinObjectAccess.class, getClass())
                .setArgs("-proc:none")
                .addInputLines("kotlin/Metadata.java", METADATA).expectUnchanged()
                .addInputLines("test/Base.java", BASE).expectUnchanged()
                .addInputLines("test/Util.java", OBJECT).expectUnchanged()
                .addInputLines("test/Use.java", """
                package test;
                class Use {
                  int a = test.Util.INSTANCE.ready();
                }
                """.split("\n"))
                .addOutputLines("test/Use.java", """
                package test;
                class Use {
                  int a = test.Util.ready();
                }
                """.split("\n"))
                .doTest();
    }
}
