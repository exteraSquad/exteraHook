package org.lsposed.lsplant;

import java.lang.reflect.Member;

public class LSPTest {

    static {
        System.loadLibrary("test");
    }

    boolean field;

    LSPTest() {
        field = false;
    }

    native static boolean initHooker();

    native static long[] simulateJitCollection();

    native static long artMethod(Member method);

    static String pendingJitMethod(String a) {
        return a;
    }

    static String movedJitMethod(String a) {
        return a;
    }

    static boolean staticMethod() {
        return false;
    }

    String normalMethod(String a, int b, long c) {
        return a + b + c;
    }

    String manyParametersMethod(String a, boolean b, byte c, short d, int e, long f, float g, double h, Integer i, Long j) {
        return a + b + c + d + e + f + g + h + i + j;
    }


    public static class NeedInitialize {
        static int x;

        static {
            x = 0;
        }

        static boolean staticMethod() {
            try {
                return x != 0;
            } catch (Throwable e) {
                return false;
            }
        }

        static boolean callStaticMethod() {
            try {
                return staticMethod();
            } catch (Throwable e) {
                return false;
            }
        }
    }

    public interface ForProxy {
        String abstractMethod(String a, boolean b, byte c, short d, int e, long f, float g, double h, Integer i, Long j);
    }

    public interface ForUnhookedProxy {
        String proxyMethod(String a);
    }
}
