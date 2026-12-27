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

    // 遮罩持续时间：70ms 兼顾不闪屏与秒开速度
    private static final long MASK_DELAY_MS = 70L;
    // 防闪屏底色（深灰，适配夜间与日间过渡，不刺眼）
    private static final int SAFE_BG_COLOR = Color.parseColor("#18191C");
    private static boolean isMapPrewarmed = false;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        // 匹配京东秒送/达达骑士相关包名
        if (!lpparam.packageName.contains("jd") && !lpparam.packageName.contains("dada") && !lpparam.packageName.contains("rider")) {
            return;
        }

        // 1. 窗口级防白屏与硬件加速
        XposedHelpers.findAndHookMethod(Activity.class, "onCreate", Bundle.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Activity activity = (Activity) param.thisObject;
                String className = activity.getClass().getName().toLowerCase();

                // 针对订单详情、导航、地图相关页面替换默认白底
                if (className.contains("order") || className.contains("map") || className.contains("detail") || className.contains("delivery")) {
                    if (activity.getWindow() != null) {
                        activity.getWindow().setBackgroundDrawable(new ColorDrawable(SAFE_BG_COLOR));
                    }
                }

                // 首次进入主页面时，空闲预热地图引擎，加速后续点开订单
                if (!isMapPrewarmed && (className.contains("main") || className.contains("home"))) {
                    isMapPrewarmed = true;
                    prewarmMapEngine(lpparam.classLoader);
                }
            }
        });

        // 2. 拦截 SurfaceView 渲染首帧，加装 70ms 极速平滑遮罩
        XposedBridge.hookAllConstructors(SurfaceView.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                final SurfaceView surfaceView = (SurfaceView) param.thisObject;
                // 启用硬件加速层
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
        
        // 创建轻量级纯色遮罩层
        final View maskView = new View(surfaceView.getContext());
        maskView.setBackgroundColor(SAFE_BG_COLOR);
        
        ViewGroup.LayoutParams params = new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        );

        if (parent instanceof FrameLayout) {
            parent.addView(maskView, params);
            // 清除 SurfaceView 自身的临时背景，避免遮挡底层地图渲染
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
                // 尝试预加载常见地图 SDK 核心类（高德/腾讯），提前触发静态代码块初始化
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
