package com.onex.app;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Reduces identity photos before Base64 encoding to keep registration payloads bounded. */
public final class ImageCompressor {
    private static final int MAX_DIMENSION = 2200;
    // Keep each side below the server's 3 MB decoded-image limit.
    private static final int MAX_JPEG_BYTES = 1536 * 1024;

    private ImageCompressor() { }

    public static String toBase64(Context context, Uri uri) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) throw new IllegalStateException("Cannot open selected image.");
            BitmapFactory.decodeStream(input, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new IllegalArgumentException("The selected file is not a supported image.");
        }

        int sample = 1;
        while ((bounds.outWidth / sample) > MAX_DIMENSION * 2
                || (bounds.outHeight / sample) > MAX_DIMENSION * 2) sample *= 2;

        Bitmap bitmap;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) throw new IllegalStateException("Cannot reopen selected image.");
            bitmap = BitmapFactory.decodeStream(input, null, options);
        }
        if (bitmap == null) throw new IllegalArgumentException("Unable to decode the selected image.");

        int largest = Math.max(bitmap.getWidth(), bitmap.getHeight());
        if (largest > MAX_DIMENSION) {
            float scale = (float) MAX_DIMENSION / (float) largest;
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap,
                    Math.max(1, Math.round(bitmap.getWidth() * scale)),
                    Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
            if (scaled != bitmap) bitmap.recycle();
            bitmap = scaled;
        }

        byte[] jpeg = null;
        for (int quality = 90; quality >= 50; quality -= 8) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output);
            jpeg = output.toByteArray();
            if (jpeg.length <= MAX_JPEG_BYTES) break;
        }
        bitmap.recycle();

        if (jpeg == null || jpeg.length > MAX_JPEG_BYTES) {
            throw new IllegalArgumentException("Photo could not be compressed within the allowed size. Choose a smaller image.");
        }
        return Base64.encodeToString(jpeg, Base64.NO_WRAP);
    }
}
