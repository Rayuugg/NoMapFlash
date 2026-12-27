package com.garnet.nomapflash;

import android.app.Activity;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Process;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    // 极速平滑渐显时长（130ms，兼顾顺滑与零延迟感）
    private static final long FADE_DURATION_MS = 130L;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!lpparam.packageName.contains("jd") && !lpparam.packageName.contains("dada") && !lpparam.packageName.contains("rider")) {
            return;
        }

        // 1. 地图平滑防闪屏（仅作用于大尺寸 TextureView / SurfaceView，零卡顿且不影响状态栏颜色）
        XC_MethodHook smoothMapHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                final View mapView = (View) param.thisObject;

                mapView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View v) {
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

        // 2. 最近任务划掉卡片时，清理全部状态栏通知并彻底结束应用进程
        XC_MethodHook taskRemovedHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Context context = (Context) param.thisObject;
                cleanNotificationsAndExit(context);
            }
        };

        // 监听 Service 和 Activity 的 onTaskRemoved 回调
        XposedHelpers.findAndHookMethod(Service.class, "onTaskRemoved", Intent.class, taskRemovedHook);
        try {
            XposedHelpers.findAndHookMethod(Activity.class, "onTaskRemoved", taskRemovedHook);
        } catch (Throwable ignored) {
            // 部分 Android 版本 Activity 无此隐藏方法，由下方 onDestroy 兜底
        }

        // 兜底机制：主页面销毁且不在任务列表中时清理通知
        XposedHelpers.findAndHookMethod(Activity.class, "onDestroy", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Activity activity = (Activity) param.thisObject;
                String className = activity.getClass().getName().toLowerCase();
                if (activity.isFinishing() && (className.contains("main") || className.contains("home"))) {
                    cleanNotificationsAndExit(activity);
                }
            }
        });
    }

    private void cleanNotificationsAndExit(Context context) {
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancelAll();
            }
            if (context instanceof Service) {
                ((Service) context).stopForeground(true);
                ((Service) context).stopSelf();
            }
        } catch (Throwable ignored) {
        }
        // 延迟 100ms 彻底结束当前进程，防止前台服务拉起残留图标
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            Process.killProcess(Process.myPid());
            System.exit(0);
        }, 100L);
    }
}
