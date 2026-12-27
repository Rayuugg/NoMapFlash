package com.garnet.nomapflash;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    private static final long MASK_DELAY_MS = 70L;
    private static final int SAFE_BG_COLOR = Color.parseColor("#18191C");
    private static boolean isMapPrewarmed = false;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!lpparam.packageName.contains("jd") && !lpparam.packageName.contains("dada") && !lpparam.packageName.contains("rider")) {
            return;
        }

        XposedHelpers.findAndHookMethod(Activity.class, "onCreate", Bundle.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Activity activity = (Activity) param.thisObject;
                String className = activity.getClass().getName().toLowerCase();

                if (className.contains("order") || className.contains("map") || className.contains("detail") || className.contains("delivery")) {
                    if (activity.getWindow() != null) {
                        activity.getWindow().setBackgroundDrawable(new ColorDrawable(SAFE_BG_COLOR));
                    }
                }

                if (!isMapPrewarmed && (className.contains("main") || className.contains("home"))) {
                    isMapPrewarmed = true;
                    prewarmMapEngine(lpparam.classLoader);
                }
            }
        });

        XposedBridge.hookAllConstructors(SurfaceView.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                final SurfaceView surfaceView = (SurfaceView) param.thisObject;
                surfaceView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                surfaceView.setBackgroundColor(SAFE_BG_COLOR);

                surfaceView.post(() -> attachSmoothMask(surfaceView));
            }
        });
    }

    private void attachSmoothMask(SurfaceView surfaceView) {
        if (!(surfaceView.getParent() instanceof ViewGroup)) {
            return;
        }
        ViewGroup parent = (ViewGroup) surfaceView.getParent();

        final View maskView = new View(surfaceView.getContext());
        maskView.setBackgroundColor(SAFE_BG_COLOR);

        ViewGroup.LayoutParams params = new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        );

        if (parent instanceof FrameLayout) {
            parent.addView(maskView, params);
            surfaceView.setBackground(null);

            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                maskView.animate()
                        .alpha(0f)
                        .setDuration(80L)
                        .withEndAction(() -> parent.removeView(maskView))
                        .start();
            }, MASK_DELAY_MS);
        }
    }

    private void prewarmMapEngine(ClassLoader classLoader) {
        Looper.myQueue().addIdleHandler(() -> {
            try {
                String[] mapClasses = {
                    "com.amap.api.maps.MapsInitializer",
                    "com.tencent.tencentmap.mapsdk.maps.TencentMapInitializer"
                };
                for (String cls : mapClasses) {
                    try {
                        Class.forName(cls, true, classLoader);
                    } catch (ClassNotFoundException ignored) {
                    }
                }
            } catch (Throwable ignored) {
            }
            return false;
        });
    }
}
