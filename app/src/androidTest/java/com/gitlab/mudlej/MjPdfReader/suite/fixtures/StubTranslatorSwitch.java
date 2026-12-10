// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.fixtures;

import android.content.ComponentName;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

public final class StubTranslatorSwitch extends ContentProvider {

    public static final String ENABLE = "enable";
    public static final String RESET = "reset";

    public static String authority(String testPackage) {
        return testPackage + ".stubtranslators";
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Context context = getContext();
        ComponentName component = arg == null ? null : ComponentName.unflattenFromString(arg);
        if (context == null || component == null) {
            throw new IllegalArgumentException("no component given to " + method);
        }
        if (!component.getPackageName().equals(context.getPackageName())) {
            throw new IllegalArgumentException(component + " is not a component of " + context.getPackageName());
        }
        int state;
        if (ENABLE.equals(method)) {
            state = PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        } else if (RESET.equals(method)) {
            state = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
        } else {
            throw new IllegalArgumentException("unknown method " + method);
        }
        context.getPackageManager().setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP);
        return Bundle.EMPTY;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
