package com.garnet.nomapflash;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    // 100ms 柔和平滑过渡
    private static final long MASK_DELAY_MS = 100L;
    // 贴近高德/腾讯地图日间底色的米白灰（不黑屏、不破坏状态栏）
    private static final int MAP_DAY_BG = Color.parseColor("#F4F4F2");
    private static boolean isMapPrewarmed = false;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!lpparam.packageName.contains("jd") && !lpparam.packageName.contains("dada") && !lpparam.packageName.contains("rider")) {
            return;
        }

        // 1. 仅针对订单/地图页面设置地图同色底色，不改动状态栏属性
        XposedHelpers.findAndHookMethod(Activity.class, "onCreate", Bundle.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Activity activity = (Activity) param.thisObject;
                String className = activity.getClass().getName().toLowerCase();

                if (className.contains("order") || className.contains("map") || className.contains("detail") || className.contains("delivery")) {
                    if (activity.getWindow() != null) {
                        activity.getWindow().setBackgroundDrawable(new ColorDrawable(MAP_DAY_BG));
                    }
                }

                if (!isMapPrewarmed && (className.contains("main") || className.contains("home"))) {
                    isMapPrewarmed = true;
                    prewarmMapEngine(lpparam.classLoader);
                }
            }
        });

        // 2. 同时拦截 SurfaceView 和 TextureView（涵盖高德/腾讯地图所有渲染视图）
        XC_MethodHook mapViewHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                final View mapView = (View) param.thisObject;
                // 避免误伤相机扫码或视频播放控件，仅处理宽大于 300px 的大尺寸视图
                mapView.post(() -> {
                    if (mapView.getWidth() > 300 && mapView.getHeight() > 300) {
                        attachSmoothMask(mapView);
                    }
                });
            }
        };

        XposedBridge.hookAllConstructors(SurfaceView.class, mapViewHook);
        XposedBridge.hookAllConstructors(TextureView.class, mapViewHook);
    }

    private void attachSmoothMask(View mapView) {
        if (!(mapView.getParent() instanceof ViewGroup)) {
            return;
        }
        ViewGroup parent = (ViewGroup) mapView.getParent();

        final View maskView = new View(mapView.getContext());
        maskView.setBackgroundColor(MAP_DAY_BG);

        ViewGroup.LayoutParams params = new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        );

        if (parent instanceof FrameLayout) {
            parent.addView(maskView, params);

            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                maskView.animate()
                        .alpha(0f)
                        .setDuration(120L)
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
