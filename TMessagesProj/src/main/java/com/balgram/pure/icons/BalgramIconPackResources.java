package com.balgram.pure.icons;

import android.content.res.AssetFileDescriptor;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.content.res.XmlResourceParser;
import android.graphics.Movie;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.util.TypedValue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/**
 * Lightweight Resources wrapper intercepting drawable loads globally across Telegram
 * (SettingsActivity, DialogsActivity, ChatActivity, ChatActivityEnterView, ChatAttachAlert,
 * ActionBarPopupWindow, ProfileActivity, and balGram Pure screens).
 *
 * Fast-path: when no icon pack or seasonal icon override is active, delegates straight
 * to the wrapped base Resources with a single volatile boolean check and zero allocations.
 * Never recurses into itself when fetching replacement drawables.
 */
@SuppressWarnings("deprecation")
public class BalgramIconPackResources extends Resources {

    private static final Object CACHE_LOCK = new Object();
    private static final WeakHashMap<Resources, WeakReference<BalgramIconPackResources>> WRAPPERS =
            new WeakHashMap<>();

    private final Resources base;

    private BalgramIconPackResources(@NonNull Resources base) {
        super(base.getAssets(), base.getDisplayMetrics(), base.getConfiguration());
        this.base = base;
    }

    @NonNull
    public static Resources wrap(@Nullable Resources raw) {
        if (raw == null) {
            return Resources.getSystem();
        }
        if (raw instanceof BalgramIconPackResources) {
            return raw;
        }
        synchronized (CACHE_LOCK) {
            WeakReference<BalgramIconPackResources> ref = WRAPPERS.get(raw);
            BalgramIconPackResources existing = ref != null ? ref.get() : null;
            if (existing != null) {
                return existing;
            }
            try {
                BalgramIconPackResources created = new BalgramIconPackResources(raw);
                WRAPPERS.put(raw, new WeakReference<>(created));
                return created;
            } catch (Throwable t) {
                return raw;
            }
        }
    }

    @NonNull
    public Resources getBaseResources() {
        return base;
    }

    @Nullable
    @Override
    public Drawable getDrawable(int id) throws NotFoundException {
        if (BalgramIconPackManager.isAnyOverrideActive()) {
            Drawable override = BalgramIconPackManager.resolveDrawable(base, id, 0, null);
            if (override != null) {
                return override;
            }
        }
        return base.getDrawable(id);
    }

    @Nullable
    @Override
    public Drawable getDrawable(int id, @Nullable Theme theme) throws NotFoundException {
        if (BalgramIconPackManager.isAnyOverrideActive()) {
            Drawable override = BalgramIconPackManager.resolveDrawable(base, id, 0, theme);
            if (override != null) {
                return override;
            }
        }
        return base.getDrawable(id, theme);
    }

    @Nullable
    @Override
    public Drawable getDrawableForDensity(int id, int density) throws NotFoundException {
        if (BalgramIconPackManager.isAnyOverrideActive()) {
            Drawable override = BalgramIconPackManager.resolveDrawable(base, id, density, null);
            if (override != null) {
                return override;
            }
        }
        return base.getDrawableForDensity(id, density);
    }

    @Nullable
    @Override
    public Drawable getDrawableForDensity(int id, int density, @Nullable Theme theme) {
        if (BalgramIconPackManager.isAnyOverrideActive()) {
            Drawable override = BalgramIconPackManager.resolveDrawable(base, id, density, theme);
            if (override != null) {
                return override;
            }
        }
        return base.getDrawableForDensity(id, density, theme);
    }

    // --- Pure delegations to wrapped Resources ---

    @NonNull
    @Override
    public CharSequence getText(int id) throws NotFoundException {
        return base.getText(id);
    }

    @Override
    public CharSequence getText(int id, CharSequence def) {
        return base.getText(id, def);
    }

    @NonNull
    @Override
    public CharSequence getQuantityText(int id, int quantity) throws NotFoundException {
        return base.getQuantityText(id, quantity);
    }

    @NonNull
    @Override
    public String getString(int id) throws NotFoundException {
        return base.getString(id);
    }

    @NonNull
    @Override
    public String getString(int id, Object... formatArgs) throws NotFoundException {
        return base.getString(id, formatArgs);
    }

    @NonNull
    @Override
    public String getQuantityString(int id, int quantity, Object... formatArgs) throws NotFoundException {
        return base.getQuantityString(id, quantity, formatArgs);
    }

    @NonNull
    @Override
    public String getQuantityString(int id, int quantity) throws NotFoundException {
        return base.getQuantityString(id, quantity);
    }

    @NonNull
    @Override
    public CharSequence[] getTextArray(int id) throws NotFoundException {
        return base.getTextArray(id);
    }

    @NonNull
    @Override
    public String[] getStringArray(int id) throws NotFoundException {
        return base.getStringArray(id);
    }

    @NonNull
    @Override
    public int[] getIntArray(int id) throws NotFoundException {
        return base.getIntArray(id);
    }

    @NonNull
    @Override
    public TypedArray obtainTypedArray(int id) throws NotFoundException {
        return base.obtainTypedArray(id);
    }

    @Override
    public float getDimension(int id) throws NotFoundException {
        return base.getDimension(id);
    }

    @Override
    public int getDimensionPixelOffset(int id) throws NotFoundException {
        return base.getDimensionPixelOffset(id);
    }

    @Override
    public int getDimensionPixelSize(int id) throws NotFoundException {
        return base.getDimensionPixelSize(id);
    }

    @Override
    public float getFraction(int id, int baseVal, int pbase) {
        return base.getFraction(id, baseVal, pbase);
    }

    @Override
    public int getColor(int id) throws NotFoundException {
        return base.getColor(id);
    }

    @Override
    public int getColor(int id, @Nullable Theme theme) throws NotFoundException {
        return base.getColor(id, theme);
    }

    @NonNull
    @Override
    public ColorStateList getColorStateList(int id) throws NotFoundException {
        return base.getColorStateList(id);
    }

    @NonNull
    @Override
    public ColorStateList getColorStateList(int id, @Nullable Theme theme) throws NotFoundException {
        return base.getColorStateList(id, theme);
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    @NonNull
    @Override
    public Typeface getFont(int id) throws NotFoundException {
        return base.getFont(id);
    }

    @RequiresApi(api = Build.VERSION_CODES.Q)
    @Override
    public float getFloat(int id) {
        return base.getFloat(id);
    }

    @Override
    public boolean getBoolean(int id) throws NotFoundException {
        return base.getBoolean(id);
    }

    @Override
    public int getInteger(int id) throws NotFoundException {
        return base.getInteger(id);
    }

    @NonNull
    @Override
    public XmlResourceParser getLayout(int id) throws NotFoundException {
        return base.getLayout(id);
    }

    @NonNull
    @Override
    public XmlResourceParser getAnimation(int id) throws NotFoundException {
        return base.getAnimation(id);
    }

    @NonNull
    @Override
    public XmlResourceParser getXml(int id) throws NotFoundException {
        return base.getXml(id);
    }

    @NonNull
    @Override
    public InputStream openRawResource(int id) throws NotFoundException {
        return base.openRawResource(id);
    }

    @NonNull
    @Override
    public InputStream openRawResource(int id, TypedValue value) throws NotFoundException {
        return base.openRawResource(id, value);
    }

    @Override
    public AssetFileDescriptor openRawResourceFd(int id) throws NotFoundException {
        return base.openRawResourceFd(id);
    }

    @Override
    public void getValue(int id, TypedValue outValue, boolean resolveRefs) throws NotFoundException {
        base.getValue(id, outValue, resolveRefs);
    }

    @Override
    public void getValueForDensity(int id, int density, TypedValue outValue, boolean resolveRefs) throws NotFoundException {
        base.getValueForDensity(id, density, outValue, resolveRefs);
    }

    @Override
    public void getValue(String name, TypedValue outValue, boolean resolveRefs) throws NotFoundException {
        base.getValue(name, outValue, resolveRefs);
    }

    @Override
    public TypedArray obtainAttributes(AttributeSet set, int[] attrs) {
        return base.obtainAttributes(set, attrs);
    }

    @Override
    public void updateConfiguration(Configuration config, DisplayMetrics metrics) {
        super.updateConfiguration(config, metrics);
        if (base != null) {
            base.updateConfiguration(config, metrics);
        }
    }

    @Override
    public DisplayMetrics getDisplayMetrics() {
        return base != null ? base.getDisplayMetrics() : super.getDisplayMetrics();
    }

    @Override
    public Configuration getConfiguration() {
        return base != null ? base.getConfiguration() : super.getConfiguration();
    }

    @Override
    public int getIdentifier(String name, String defType, String defPackage) {
        return base.getIdentifier(name, defType, defPackage);
    }

    @Override
    public String getResourceName(int resid) throws NotFoundException {
        return base.getResourceName(resid);
    }

    @Override
    public String getResourcePackageName(int resid) throws NotFoundException {
        return base.getResourcePackageName(resid);
    }

    @Override
    public String getResourceTypeName(int resid) throws NotFoundException {
        return base.getResourceTypeName(resid);
    }

    @Override
    public String getResourceEntryName(int resid) throws NotFoundException {
        return base.getResourceEntryName(resid);
    }

    @Override
    public void parseBundleExtras(XmlResourceParser parser, Bundle outBundle) throws IOException, XmlPullParserException {
        base.parseBundleExtras(parser, outBundle);
    }

    @Override
    public void parseBundleExtra(String tagName, AttributeSet attrs, Bundle outBundle) throws XmlPullParserException {
        base.parseBundleExtra(tagName, attrs, outBundle);
    }

    @Override
    public Movie getMovie(int id) throws NotFoundException {
        return base.getMovie(id);
    }
}
