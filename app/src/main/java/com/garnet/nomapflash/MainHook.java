package com.garnet.nomapflash;

import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    // 极速平滑渐显时长（130ms，兼顾顺滑与零延迟感）
    private static final long FADE_DURATION_MS = 130L;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!lpparam.packageName.contains("jd") && !lpparam.packageName.contains("dada") && !lpparam.packageName.contains("rider")) {
            return;
        }

        // 仅针对地图专用渲染视图（TextureView / SurfaceView），绝对不碰 Activity 窗口和 WebView
        XC_MethodHook smoothMapHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                final View mapView = (View) param.thisObject;

                // 仅在视图首次附着到窗口时触发一次，零性能损耗
                mapView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View v) {
                        // 过滤掉小尺寸控件（如扫码框、小图标），仅作用于大尺寸地图画布
                        v.post(() -> {
                            if (v.getWidth() > 400 && v.getHeight() > 400) {
                                v.setAlpha(0f);
                                v.animate()
                                        .alpha(1f)
                                        .setStartDelay(50L)
                                        .setDuration(FADE_DURATION_MS)
                                        .setInterpolator(new DecelerateInterpolator())
                                        .start();
                            }
                        });
                        v.removeOnAttachStateChangeListener(this);
                    }

                    @Override
                    public void onViewDetachedFromWindow(View v) {
                    }
                });
            }
        };

        XposedBridge.hookAllConstructors(TextureView.class, smoothMapHook);
        XposedBridge.hookAllConstructors(SurfaceView.class, smoothMapHook);
    }
}
