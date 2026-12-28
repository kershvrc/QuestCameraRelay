package local.quest.relay;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.ImageView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// A single outstanding decode per preview keeps slow devices from queuing stale frames.
final class Preview extends ImageView implements Runnable {
    private final int channel;
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private boolean active;
    private byte[] shown;

    Preview(Context context, int channel) {
        super(context);
        this.channel = channel;
        setScaleType(ScaleType.FIT_CENTER);
        setVisibility(GONE);
    }

    void enable(boolean enabled) {
        setVisibility(enabled ? VISIBLE : GONE);
        update();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        update();
    }

    private void update() {
        active = isAttachedToWindow() && getVisibility() == VISIBLE
                && getWindowVisibility() == VISIBLE;
        removeCallbacks(this);
        if (active) post(this);
        else {
            shown = null;
            setImageDrawable(null);
        }
    }

    private boolean busy;

    @Override public void run() {
        if (!active || busy || decoder.isShutdown()) return;
        Feed[] feeds = Relay.running;
        Feed source = feeds == null ? null : feeds[channel];
        byte[] jpeg = source == null ? null : source.snapshot();
        if (jpeg == null) {
            shown = null;
            setImageDrawable(null);
        } else if (jpeg != shown) {
            busy = true;
            decoder.execute(() -> {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
                options.inJustDecodeBounds = false;
                options.inSampleSize = 1;
                while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 640)
                    options.inSampleSize *= 2;
                Bitmap image = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
                post(() -> {
                    busy = false;
                    if (!active) return;
                    if (Relay.running == feeds && source.live) {
                        shown = jpeg;
                        setImageBitmap(image);
                    }
                    postDelayed(this, 80);
                });
            });
            return;
        }
        postDelayed(this, 120);
    }

    @Override protected void onDetachedFromWindow() {
        active = false;
        removeCallbacks(this);
        decoder.shutdownNow();
        super.onDetachedFromWindow();
    }
}
