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
        if (context == null || uri == null) {
            throw new IllegalArgumentException("A valid image selection is required.");
        }

        ContentResolver resolver = context.getContentResolver();
        Bitmap bitmap = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream input = resolver.openInputStream(uri)) {
                if (input == null) throw new IllegalStateException("Cannot open selected image.");
                BitmapFactory.decodeStream(input, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw new IllegalArgumentException("The selected file is not a supported image.");
            }

            // Downsample at decode time to cap the bitmap allocation at about 10 MB
            // (2200 x 2200 RGB_565), instead of decoding a 4400-pixel image and
            // allocating a second bitmap while scaling it.
            int sample = 1;
            while ((bounds.outWidth / sample) > MAX_DIMENSION
                    || (bounds.outHeight / sample) > MAX_DIMENSION) {
                if (sample > (1 << 29)) {
                    throw new IllegalArgumentException("The selected image dimensions are not supported.");
                }
                sample *= 2;
            }

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            try (InputStream input = resolver.openInputStream(uri)) {
                if (input == null) throw new IllegalStateException("Cannot reopen selected image.");
                bitmap = BitmapFactory.decodeStream(input, null, options);
            }
            if (bitmap == null) {
                throw new IllegalArgumentException("Unable to decode the selected image.");
            }

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] jpeg = null;
            for (int quality = 90; quality >= 50; quality -= 8) {
                output.reset();
                boolean compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output);
                if (!compressed) {
                    throw new IllegalArgumentException("Unable to compress the selected image.");
                }
                jpeg = output.toByteArray();
                if (jpeg.length <= MAX_JPEG_BYTES) break;
            }

            if (jpeg == null || jpeg.length == 0 || jpeg.length > MAX_JPEG_BYTES) {
                throw new IllegalArgumentException(
                        "Photo could not be compressed within the allowed size. Choose a smaller image.");
            }
            return Base64.encodeToString(jpeg, Base64.NO_WRAP);
        } catch (OutOfMemoryError memoryError) {
            throw new IllegalArgumentException(
                    "The selected photo is too large for this device. Choose a smaller image.", memoryError);
        } finally {
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        }
    }
}
