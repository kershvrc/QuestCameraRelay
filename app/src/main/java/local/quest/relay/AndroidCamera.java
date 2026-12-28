package local.quest.relay;

import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.hardware.camera2.*;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

final class AndroidCamera {
    static void list(Context ctx, List<String> names, List<String> ids) {
        CameraManager manager = ctx.getSystemService(CameraManager.class);
        try {
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics c = manager.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                String label = Objects.equals(facing, CameraCharacteristics.LENS_FACING_BACK) ? "Rear" :
                    Objects.equals(facing, CameraCharacteristics.LENS_FACING_FRONT) ? "Front" : "External";
                names.add("Android Camera · " + label + " (" + id + ")");
                ids.add(id);
            }
        } catch (CameraAccessException | RuntimeException e) {
            android.util.Log.w("RelayCamera", e.toString());
        }
    }

    static void capture(Context ctx, String id, Feed feed) throws Exception {
        CameraManager manager = ctx.getSystemService(CameraManager.class);
        Size[] sizes = manager.getCameraCharacteristics(id)
            .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            .getOutputSizes(ImageFormat.YUV_420_888);
        if (sizes == null || sizes.length == 0) throw new IOException("No supported camera sizes");
        Size size = Collections.min(Arrays.asList(sizes), Comparator.comparingInt(
            s -> Math.abs(s.getWidth()-640) + Math.abs(s.getHeight()-480)));
        HandlerThread worker = new HandlerThread("Camera-" + id);
        worker.start();
        Handler handler = new Handler(worker.getLooper());
        AtomicReference<String> error = new AtomicReference<>();
        AtomicReference<CameraDevice> device = new AtomicReference<>();
        feed.status = "Opening Android Camera " + id;
        try (ImageReader reader = ImageReader.newInstance(size.getWidth(), size.getHeight(),
                ImageFormat.YUV_420_888, 3)) {
            byte[] pixels = new byte[size.getWidth()*size.getHeight()*3/2];
            ByteArrayOutputStream jpeg = new ByteArrayOutputStream(65536);
            reader.setOnImageAvailableListener(source -> {
                try (Image image = source.acquireLatestImage()) {
                    if (image == null || !feed.live) return;
                    int w = image.getWidth(), h = image.getHeight();
                    Image.Plane[] planes = image.getPlanes();
                    copy(planes[0], pixels, 0, w, h, 1);
                    copy(planes[2], pixels, w*h, w/2, h/2, 2);
                    copy(planes[1], pixels, w*h+1, w/2, h/2, 2);
                    jpeg.reset();
                    if (new YuvImage(pixels, ImageFormat.NV21, w, h, null)
                            .compressToJpeg(new Rect(0,0,w,h), 85, jpeg)) {
                        feed.publish(jpeg.toByteArray());
                        feed.status = "Android Camera " + id + " · " + size;
                    }
                } catch (RuntimeException e) { error.set(e.toString()); }
            }, handler);
            manager.openCamera(id, new CameraDevice.StateCallback() {
                public void onDisconnected(CameraDevice d) { d.close(); error.set("Camera disconnected"); }
                public void onError(CameraDevice d, int code) { d.close(); error.set("Camera error " + code); }
                public void onOpened(CameraDevice d) {
                    device.set(d);
                    if (!feed.live) { d.close(); return; }
                    try {
                        CaptureRequest.Builder request = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        request.addTarget(reader.getSurface());
                        d.createCaptureSession(Collections.singletonList(reader.getSurface()),
                            new CameraCaptureSession.StateCallback() {
                                public void onConfigureFailed(CameraCaptureSession session) {
                                    error.set("Camera configuration failed");
                                }
                                public void onConfigured(CameraCaptureSession session) {
                                    if (!feed.live) { session.close(); return; }
                                    try { session.setRepeatingRequest(request.build(), null, handler); }
                                    catch (Exception e) { error.set(e.toString()); }
                                }
                            }, handler);
                    } catch (Exception e) { error.set(e.toString()); }
                }
            }, handler);
            long start = System.nanoTime();
            while (feed.live && error.get() == null) {
                if (System.nanoTime() - Math.max(start,feed.last) > 10000000000L)
                    throw new IOException("Camera timed out");
                Thread.sleep(100);
            }
            if (error.get()!=null) throw new IOException(error.get());
        } finally {
            if (device.get()!=null) device.get().close();
            worker.quitSafely();
            worker.join(1500);
        }
    }

    // YUV_420_888 planes can contain row padding or interleaved chroma.
    private static void copy(Image.Plane plane, byte[] output, int offset, int w, int h, int step) {
        ByteBuffer data = plane.getBuffer();
        int row = plane.getRowStride(), pixel = plane.getPixelStride(), base = data.position();
        for (int y=0; y<h; y++) {
            int start = base + y*row;
            if (pixel==1 && step==1) {
                data.position(start);
                data.get(output, offset, w);
                offset += w;
            } else {
                for (int x=0; x<w; x++, offset+=step) output[offset] = data.get(start+x*pixel);
            }
        }
    }
}
