package com.camprofile;

import android.content.SharedPreferences;
import android.util.Log;

import io.github.libxposed.api.XposedModule;

import java.lang.reflect.Method;

public class Hook extends XposedModule {
    private static final String PKG = "com.oplus.camera";
    private static final String TAG = "CamProfile";
    private SharedPreferences prefs;

    private String[] cur() {
        int i = 2;
        try { i = prefs.getInt("idx", 2); } catch (Throwable ignored) {}
        if (i < 0 || i >= Profiles.ALL.length) i = 2;
        return Profiles.ALL[i];
    }

    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
        if (!PKG.equals(param.getPackageName())) return;
        try { prefs = getRemotePreferences("profile"); }
        catch (Throwable t) { log(Log.ERROR, TAG, "prefs: " + t); }
        ClassLoader cl = param.getDefaultClassLoader();
        hookWatermark(cl);
        hookExif(cl);
    }

    private void hookWatermark(ClassLoader cl) {
        Class<?> u;
        try { u = cl.loadClass("com.oplus.camera.util.Util"); }
        catch (Throwable t) { log(Log.ERROR, TAG, "Util not found"); return; }
        for (Method m : u.getDeclaredMethods()) {
            String n = m.getName();
            if (!n.equals("getMarketName") && !n.equals("getVendorMarketName")) continue;
            try { hook(m).intercept(chain -> cur()[0]); }
            catch (Throwable t) { log(Log.ERROR, TAG, "hook " + n + ": " + t); }
        }
        log(Log.INFO, TAG, "watermark hooked");
    }

    private void hookExif(ClassLoader cl) {
        Class<?> x;
        try { x = cl.loadClass("com.oplus.exif.OplusExifInterface"); }
        catch (Throwable t) { log(Log.ERROR, TAG, "OplusExifInterface not found"); return; }
        for (Method m : x.getDeclaredMethods()) {
            if (!m.getName().equals("writeExif")) continue;
            try {
                hook(m).intercept(chain -> {
                    try { beforeWriteExif(chain.getThisObject(), chain.getArg(0)); }
                    catch (Throwable t) { log(Log.ERROR, TAG, "writeExif: " + t); }
                    return chain.proceed();
                });
            } catch (Throwable t) { log(Log.ERROR, TAG, "hook writeExif: " + t); }
        }
        log(Log.INFO, TAG, "exif hooked");
    }

    private void beforeWriteExif(Object self, Object a0) {
        if (!(a0 instanceof byte[])) return;
        String[] pr = cur();
        int n = patch((byte[]) a0, pr);
        try {  // also fix the interface's own copy
            int[] ids = {271, 272, 305};
            String[] vals = {pr[1], pr[2], pr[3]};
            for (int k = 0; k < 3; k++) {
                Object tag = call(self, "buildTag", ids[k], vals[k]);
                if (tag != null) call(self, "setTag", tag);
            }
        } catch (Throwable t) { log(Log.ERROR, TAG, "setTag: " + t); }
        log(Log.INFO, TAG, "patched " + n + " tag(s) -> " + pr[2]);
    }

    private static Object call(Object o, String name, Object... a) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!m.getName().equals(name) || m.getParameterTypes().length != a.length) continue;
                try { m.setAccessible(true); return m.invoke(o, a); }
                catch (IllegalArgumentException ignored) {}
            }
        }
        throw new NoSuchMethodException(name);
    }

    private static int u16(byte[] a, int o, boolean le) {
        return le ? ((a[o] & 0xff) | ((a[o + 1] & 0xff) << 8))
                  : (((a[o] & 0xff) << 8) | (a[o + 1] & 0xff));
    }

    private static long u32(byte[] a, int o, boolean le) {
        long v = le ? ((a[o] & 0xffL) | ((a[o + 1] & 0xffL) << 8) | ((a[o + 2] & 0xffL) << 16) | ((a[o + 3] & 0xffL) << 24))
                    : (((a[o] & 0xffL) << 24) | ((a[o + 1] & 0xffL) << 16) | ((a[o + 2] & 0xffL) << 8) | (a[o + 3] & 0xffL));
        return v & 0xffffffffL;
    }

    /** Patches Make/Model/Software in IFD0 in place. Strings must fit the existing slot. */
    private int patch(byte[] a, String[] p) {
        try {
            if (a.length < 64 || (a[0] & 0xff) != 0xff || (a[1] & 0xff) != 0xd8
                    || (a[2] & 0xff) != 0xff || (a[3] & 0xff) != 0xe1) return 0;
            final int base = 12;
            boolean le = (a[base] & 0xff) == 0x49;
            int ifd = base + (int) u32(a, base + 4, le);
            int n = u16(a, ifd, le), done = 0;
            for (int i = 0; i < n; i++) {
                int e = ifd + 2 + 12 * i;
                int tag = u16(a, e, le), type = u16(a, e + 2, le), cnt = (int) u32(a, e + 4, le);
                String want = tag == 0x010F ? p[1] : tag == 0x0110 ? p[2] : tag == 0x0131 ? p[3] : null;
                if (want == null || type != 2) continue;
                if (want.length() + 1 > cnt) {
                    log(Log.WARN, TAG, "too long for tag 0x" + Integer.toHexString(tag)
                            + " (max " + (cnt - 1) + "): " + want);
                    continue;
                }
                int off = cnt > 4 ? base + (int) u32(a, e + 8, le) : e + 8;
                for (int k = 0; k < cnt; k++) a[off + k] = (byte) (k < want.length() ? want.charAt(k) : 0);
                done++;
            }
            return done;
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "patch error: " + t);
            return 0;
        }
    }
}
