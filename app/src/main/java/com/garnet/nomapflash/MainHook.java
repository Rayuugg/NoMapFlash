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
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.webkit.WebView;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    // 等待内置地图完成首帧瓦片绘制的缓冲时间（ms）
    private static final long RENDER_BUFFER_MS = 120L;
    // 地图平滑显现的渐变动画时长（ms）
    private static final long SMOOTH_FADE_MS = 220L;
    // 柔和米白底色，完全匹配地图底色且不影响状态栏图标
    private static final int MAP_BG_COLOR = Color.parseColor("#F5F5F3");

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!lpparam.packageName.contains("jd") && !lpparam.packageName.contains("dada") && !lpparam.packageName.contains("rider")) {
            return;
        }

        // 1. 订单页面窗口背景防闪烁 + 强制硬件加速合成
        XposedHelpers.findAndHookMethod(Activity.class, "onCreate", Bundle.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Activity activity = (Activity) param.thisObject;
                String className = activity.getClass().getName().toLowerCase();
                if (className.contains("order") || className.contains("map") || className.contains("detail") || className.contains("delivery")) {
                    if (activity.getWindow() != null) {
                        activity.getWindow().setBackgroundDrawable(new ColorDrawable(MAP_BG_COLOR));
                        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
                    }
                }
            }
        });

        // 2. 拦截内置地图渲染视图（TextureView / SurfaceView / WebView），让视图本体平滑淡入
        XC_MethodHook smoothRenderHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                final View mapView = (View) param.thisObject;

                // 跳过系统内部极小控件，仅处理地图级别的大视图
                mapView.post(() -> {
                    if (mapView.getWidth() > 350 && mapView.getHeight() > 350) {
                        startSmoothReveal(mapView);
                    }
                });
            }
        };

        XposedBridge.hookAllConstructors(TextureView.class, smoothRenderHook);
        XposedBridge.hookAllConstructors(SurfaceView.class, smoothRenderHook);
        XposedBridge.hookAllConstructors(WebView.class, smoothRenderHook);
    }

    private void startSmoothReveal(final View mapView) {
        // 防止同一视图重复触发动画
        if ("smooth_revealed".equals(mapView.getTag())) {
            return;
        }
        mapView.setTag("smooth_revealed");

        // 初始隐藏首帧未渲染完的生硬画面，露出底层柔和米白背景
        mapView.setAlpha(0f);

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            mapView.animate()
                    .alpha(1f)
                    .setDuration(SMOOTH_FADE_MS)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }, RENDER_BUFFER_MS);
    }
}
