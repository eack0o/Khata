package com.khata.expensetracker.pdf;

import android.content.Context;
import android.graphics.Bitmap;

import com.googlecode.tesseract.android.TessBaseAPI;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** 100% offline on-device OCR using Tesseract4Android (no Google Play Services, no cloud). */
public final class TessOcr {
    private static final String ASSET_PATH = "tessdata/eng.traineddata";
    private static final int PSM_SINGLE_BLOCK = 6;
    private static final int MAX_WIDTH = 1600;
    private static final Object LOCK = new Object();

    private TessOcr() {}

    public static String extractText(Context ctx, Bitmap source) throws IOException {
        if (source == null) return "";
        synchronized (LOCK) {
            File dataRoot = ensureTrainedData(ctx.getApplicationContext());
            Bitmap work = prepareBitmap(source);
            TessBaseAPI tess = new TessBaseAPI();
            try {
                boolean ok = tess.init(dataRoot.getAbsolutePath(), "eng", TessBaseAPI.OEM_LSTM_ONLY);
                if (!ok) {
                    throw new IOException("Tesseract failed to initialize");
                }
                tess.setPageSegMode(PSM_SINGLE_BLOCK);
                tess.setImage(work);
                String text = tess.getUTF8Text();
                return text == null ? "" : text.trim();
            } finally {
                tess.recycle();
                if (work != source && !work.isRecycled()) {
                    work.recycle();
                }
            }
        }
    }

    private static Bitmap prepareBitmap(Bitmap src) {
        int w = src.getWidth();
        int h = src.getHeight();
        Bitmap scaled = src;
        if (w > MAX_WIDTH) {
            int newH = Math.max(1, Math.round(h * (MAX_WIDTH / (float) w)));
            scaled = Bitmap.createScaledBitmap(src, MAX_WIDTH, newH, true);
        }
        if (scaled.getConfig() != Bitmap.Config.ARGB_8888) {
            Bitmap copy = scaled.copy(Bitmap.Config.ARGB_8888, false);
            if (scaled != src && !scaled.isRecycled()) scaled.recycle();
            return copy;
        }
        return scaled;
    }

    private static File ensureTrainedData(Context ctx) throws IOException {
        File dataRoot = new File(ctx.getFilesDir(), "tesseract");
        File tessDir = new File(dataRoot, "tessdata");
        if (!tessDir.exists() && !tessDir.mkdirs()) {
            throw new IOException("Cannot create tessdata directory");
        }
        File target = new File(tessDir, "eng.traineddata");
        if (target.exists() && target.length() > 1_000_000L) {
            return dataRoot;
        }
        File tmp = new File(tessDir, "eng.traineddata.tmp");
        try (InputStream in = ctx.getAssets().open(ASSET_PATH);
             FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            out.flush();
        }
        if (!tmp.renameTo(target)) {
            throw new IOException("Failed to finalize eng.traineddata");
        }
        return dataRoot;
    }
}
