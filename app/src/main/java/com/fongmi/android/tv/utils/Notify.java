package com.fongmi.android.tv.utils;

import android.Manifest;
import android.app.Notification;
import android.content.Context;
import android.content.pm.PackageManager;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.app.NotificationChannelCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.databinding.ViewProgressBinding;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class Notify {

    public static final String DEFAULT = "default";
    public static final int ID = 9527;
    private AlertDialog mDialog;
    private Toast mToast;

    private static class Loader {
        static volatile Notify INSTANCE = new Notify();
    }

    private static Notify get() {
        return Loader.INSTANCE;
    }

    private static Context notificationContext() {
        Context base = App.get().getBaseContext();
        // A fresh context keeps the notification service from caching App's hooked identity.
        return base.createConfigurationContext(base.getResources().getConfiguration());
    }

    public static void createChannel() {
        try {
            NotificationManagerCompat notifyMgr = NotificationManagerCompat.from(notificationContext());
            notifyMgr.createNotificationChannel(new NotificationChannelCompat.Builder(DEFAULT, NotificationManagerCompat.IMPORTANCE_LOW).setName("TV").build());
        } catch (SecurityException e) {
            Log.w("Notify", "Notification channel creation denied", e);
        }
    }

    public static String getError(int resId, Throwable e) {
        if (TextUtils.isEmpty(e.getMessage())) return ResUtil.getString(resId);
        return ResUtil.getString(resId) + "\n" + e.getMessage();
    }

    public static void show(Notification notification) {
        try {
            Context context = notificationContext();
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
            NotificationManagerCompat.from(context).notify(ID, notification);
        } catch (SecurityException e) {
            Log.w("Notify", "Notification posting denied", e);
        }
    }

    public static void show(int resId) {
        if (resId != 0) show(ResUtil.getString(resId));
    }

    public static void show(String text) {
        if (!TextUtils.isEmpty(text)) get().makeText(text);
    }

    public static void progress(Context context) {
        dismiss();
        get().create(context);
    }

    public static void dismiss() {
        try {
            if (get().mDialog != null) get().mDialog.dismiss();
        } catch (Exception ignored) {
        }
    }

    public static void dismissToast() {
        try {
            if (get().mToast != null) get().mToast.cancel();
        } catch (Exception ignored) {
        }
    }

    private void create(Context context) {
        ViewProgressBinding binding = ViewProgressBinding.inflate(LayoutInflater.from(context));
        mDialog = new WebHtvAlertDialogBuilder(context).setView(binding.getRoot()).create();
        mDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        mDialog.show();
    }

    private void makeText(String text) {
        if (mToast != null) mToast.cancel();
        mToast = Toast.makeText(App.get(), text, Toast.LENGTH_LONG);
        mToast.show();
    }

    /**
     * 持久错误弹窗：不自动消失（必须点按钮关闭）+ 带「复制」按钮。
     * 用于严重错误（如代理内核崩溃），Toast 一闪而过不够。
     */
    public static void alert(String title, String message) {
        try {
            android.content.Context ctx = App.get();
            android.content.ClipboardManager cm = (android.content.ClipboardManager) ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            new MaterialAlertDialogBuilder(ctx)
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton("复制", (d, w) -> {
                        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("crash-log", message));
                        show("已复制到剪贴板");
                    })
                    .setNegativeButton("关闭", null)
                    .show();
        } catch (Throwable ignored) {
            show(title + ": " + message);
        }
    }
}
