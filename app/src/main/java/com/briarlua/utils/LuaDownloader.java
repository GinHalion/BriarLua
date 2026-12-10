package com.briarlua.utils;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import androidx.annotation.Keep;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.Authenticator;
import okhttp3.Call;
import okhttp3.Credentials;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okhttp3.Route;
import okio.Buffer;
import okio.BufferedSink;
import okio.Okio;
import okio.Sink;
import okio.Timeout;
@Keep
public final class LuaDownloader {
    @Keep
    public interface Listener {
        void onStart();
        void onRetry(int attempt);
        void onProgress(long current, long total, long speed);
        void onComplete(String result, int code);
        void onError(String message);
        void onPause();
        void onResume();
        void onCancel();
    }
    public static final int IDLE = 0;
    public static final int RUNNING = 1;
    public static final int PAUSED = 2;
    public static final int COMPLETED = 3;
    public static final int FAILED = 4;
    public static final int CANCELLED = 5;
    private static final String TAG = "LuaDownloader";
    private static final long RETRY_DELAY_MS = 500;
    private static final int IO_BUFFER_SIZE = 16384;
    private static final int MAX_ERROR_BODY = 200;
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "LuaDownloader");
            t.setDaemon(true);
            return t;
        }
    });
    private static final OkHttpClient BASE_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private final String mUrl;
    private final boolean mUpload;
    private String mFilePath;
    private final List<String[]> mHeaders = new ArrayList<>();
    private final List<String[]> mFormFields = new ArrayList<>();
    private String mFileField = "file";
    private String mContentType;
    private String mMethod = "POST";
    private String mProxyHost;
    private int mProxyPort;
    private String mProxyType = "HTTP";
    private String mProxyUser;
    private String mProxyPassword;
    private Listener mListener;
    private int mRetryCount = 3;
    private long mProgressIntervalMs = 150;
    private OkHttpClient mClient = BASE_CLIENT;
    private volatile Call mCall;
    private final AtomicInteger mState = new AtomicInteger(IDLE);
    private volatile long mCurrentBytes;
    private volatile long mTotalBytes = -1;
    private volatile String mValidator;
    private long mSent;
    private long mLastProgressAt;
    private long mLastProgressBytes;
    private LuaDownloader(String url, boolean upload, String filePath) {
        mUrl = url;
        mUpload = upload;
        mFilePath = filePath;
    }
    public static LuaDownloader download(String url) {
        return new LuaDownloader(url, false, null);
    }
    public static LuaDownloader upload(String url, String filePath) {
        return new LuaDownloader(url, true, filePath);
    }
    public LuaDownloader saveTo(String filePath) {
        if (mUpload) {
            throw new IllegalStateException("saveTo is only for downloads, use upload(url, filePath)");
        }
        mFilePath = filePath;
        return this;
    }
    public LuaDownloader addHeader(String name, String value) {
        if (name != null && value != null) {
            mHeaders.add(new String[]{name, value});
        }
        return this;
    }
    public LuaDownloader addFormField(String name, String value) {
        if (!mUpload) {
            throw new IllegalStateException("addFormField is only for uploads");
        }
        if (name != null && value != null) {
            mFormFields.add(new String[]{name, value});
        }
        return this;
    }
    public LuaDownloader setFileField(String name) {
        if (!mUpload) {
            throw new IllegalStateException("setFileField is only for uploads");
        }
        if (name != null && !name.trim().isEmpty()) {
            mFileField = name.trim();
        }
        return this;
    }
    public LuaDownloader setContentType(String contentType) {
        if (!mUpload) {
            throw new IllegalStateException("setContentType is only for uploads");
        }
        mContentType = contentType;
        return this;
    }
    public LuaDownloader setMethod(String method) {
        if (!mUpload) {
            throw new IllegalStateException("setMethod is only for uploads");
        }
        if (method != null && !method.trim().isEmpty()) {
            mMethod = method.trim().toUpperCase();
        }
        return this;
    }
    public LuaDownloader setProxy(String host, int port) {
        return setProxy(host, port, "HTTP");
    }
    public LuaDownloader setProxy(String host, int port, String type) {
        mProxyHost = host;
        mProxyPort = port;
        mProxyType = (type == null || type.trim().isEmpty()) ? "HTTP" : type.trim();
        return this;
    }
    public LuaDownloader setProxyAuth(String user, String password) {
        mProxyUser = user;
        mProxyPassword = password;
        return this;
    }
    public LuaDownloader setRetryCount(int count) {
        mRetryCount = Math.max(0, Math.min(10, count));
        return this;
    }
    public LuaDownloader setProgressInterval(long millis) {
        mProgressIntervalMs = Math.max(0, millis);
        return this;
    }
    public LuaDownloader setListener(Listener listener) {
        mListener = listener;
        return this;
    }
    public void start() {
        int s = mState.get();
        if (s == RUNNING || s == COMPLETED) {
            return;
        }
        if (s == PAUSED) {
            resume();
            return;
        }
        String problem = validate();
        if (problem != null) {
            mState.set(FAILED);
            notifyError(problem);
            return;
        }
        if (!mState.compareAndSet(IDLE, RUNNING)
                && !mState.compareAndSet(FAILED, RUNNING)
                && !mState.compareAndSet(CANCELLED, RUNNING)) {
            return;
        }
        mClient = buildClient();
        notifyStart();
        EXECUTOR.execute(mUpload ? this::runUploadLoop : this::runDownloadLoop);
    }
    public void pause() {
        if (mState.compareAndSet(RUNNING, PAUSED)) {
            Call c = mCall;
            if (c != null) {
                c.cancel();
            }
        }
    }
    public void resume() {
        if (mState.compareAndSet(PAUSED, RUNNING)) {
            notifyResumed();
            EXECUTOR.execute(mUpload ? this::runUploadLoop : this::runDownloadLoop);
        }
    }
    public void cancel() {
        cancel(false);
    }
    public void cancel(boolean deleteFile) {
        if (mState.compareAndSet(RUNNING, CANCELLED)) {
            deletePartial(deleteFile);
            Call c = mCall;
            if (c != null) {
                c.cancel();
            }
            return;
        }
        if (mState.get() == COMPLETED) {
            return;
        }
        if (mState.compareAndSet(IDLE, CANCELLED)
                || mState.compareAndSet(PAUSED, CANCELLED)
                || mState.compareAndSet(FAILED, CANCELLED)) {
            deletePartial(deleteFile);
            notifyCancelled();
        }
    }
    public int getState() {
        return mState.get();
    }
    public boolean isRunning() {
        return mState.get() == RUNNING;
    }
    public boolean isPaused() {
        return mState.get() == PAUSED;
    }
    public boolean isCompleted() {
        return mState.get() == COMPLETED;
    }
    public boolean isFailed() {
        return mState.get() == FAILED;
    }
    public boolean isCancelled() {
        return mState.get() == CANCELLED;
    }
    public long getCurrentBytes() {
        return mCurrentBytes;
    }
    public long getTotalBytes() {
        return mTotalBytes;
    }
    private String validate() {
        if (mUrl == null || mUrl.trim().isEmpty()) {
            return "url 不能为空";
        }
        if (mFilePath == null || mFilePath.trim().isEmpty()) {
            return mUpload ? "上传文件路径为空" : "未调用 saveTo(filePath) 指定保存位置";
        }
        if (mUpload && !new File(mFilePath).isFile()) {
            return "上传文件不存在: " + mFilePath;
        }
        return null;
    }
    private void deletePartial(boolean deleteFile) {
        if (deleteFile && !mUpload && mFilePath != null) {
            try {
                new File(mFilePath).delete();
            } catch (Throwable ignored) {
            }
        }
    }
    private void runDownloadLoop() {
        int attempt = 0;
        while (true) {
            if (mState.get() != RUNNING) {
                finishFromState();
                return;
            }
            try {
                executeDownload();
                return;
            } catch (IOException e) {
                int s = mState.get();
                if (s == PAUSED) {
                    notifyPaused();
                    return;
                }
                if (s == CANCELLED) {
                    notifyCancelled();
                    return;
                }
                if (e instanceof FileNotFoundException) {
                    mState.compareAndSet(RUNNING, FAILED);
                    notifyError(e.toString());
                    return;
                }
                attempt++;
                if (attempt > mRetryCount) {
                    if (mState.compareAndSet(RUNNING, FAILED)) {
                        notifyError("下载失败(已重试 " + mRetryCount + " 次): " + e);
                    } else {
                        finishFromState();
                    }
                    return;
                }
                notifyRetry(attempt);
                if (!sleep()) {
                    finishFromState();
                    return;
                }
            } catch (Throwable t) {
                mState.compareAndSet(RUNNING, FAILED);
                notifyError(t.toString());
                return;
            }
        }
    }
    private void runUploadLoop() {
        int attempt = 0;
        while (true) {
            if (mState.get() != RUNNING) {
                finishFromState();
                return;
            }
            try {
                executeUpload();
                return;
            } catch (IOException e) {
                int s = mState.get();
                if (s == PAUSED) {
                    notifyPaused();
                    return;
                }
                if (s == CANCELLED) {
                    notifyCancelled();
                    return;
                }
                if (e instanceof FileNotFoundException) {
                    mState.compareAndSet(RUNNING, FAILED);
                    notifyError(e.toString());
                    return;
                }
                attempt++;
                if (attempt > mRetryCount) {
                    if (mState.compareAndSet(RUNNING, FAILED)) {
                        notifyError("上传失败(已重试 " + mRetryCount + " 次): " + e);
                    } else {
                        finishFromState();
                    }
                    return;
                }
                notifyRetry(attempt);
                if (!sleep()) {
                    finishFromState();
                    return;
                }
            } catch (Throwable t) {
                mState.compareAndSet(RUNNING, FAILED);
                notifyError(t.toString());
                return;
            }
        }
    }
    private void finishFromState() {
        int s = mState.get();
        if (s == PAUSED) {
            notifyPaused();
        } else if (s == CANCELLED) {
            notifyCancelled();
        }
    }
    private boolean sleep() {
        try {
            Thread.sleep(RETRY_DELAY_MS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
    private void executeDownload() throws IOException {
        if (mState.get() != RUNNING) {
            throw new IOException("aborted");
        }
        File file = new File(mFilePath);
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
            throw new IOException("无法创建目录: " + parent);
        }
        long offset = file.isFile() ? file.length() : 0;
        Request.Builder rb = new Request.Builder().url(mUrl).get();
        applyHeaders(rb);
        if (offset > 0) {
            rb.header("Range", "bytes=" + offset + "-");
            String validator = mValidator;
            if (validator != null && !validator.isEmpty()) {
                rb.header("If-Range", validator);
            }
        }
        Call call = mClient.newCall(rb.build());
        mCall = call;
        Response response = call.execute();
        try {
            int code = response.code();
            if (code == 416) {
                long total = parseContentRangeTotal(response.header("Content-Range"));
                long size = file.length();
                mTotalBytes = total >= 0 ? total : size;
                mCurrentBytes = size;
                if (mState.compareAndSet(RUNNING, COMPLETED)) {
                    notifyComplete(mFilePath, code);
                } else {
                    finishFromState();
                }
                return;
            }
            if (code != 200 && code != 206) {
                throw new IOException("HTTP " + code + " " + mUrl);
            }
            ResponseBody body = response.body();
            if (body == null) {
                throw new IOException("响应体为空");
            }
            String etag = response.header("ETag");
            if (etag != null && !etag.isEmpty()) {
                mValidator = etag;
            } else {
                String lastModified = response.header("Last-Modified");
                if (lastModified != null && !lastModified.isEmpty()) {
                    mValidator = lastModified;
                }
            }
            boolean resumed = code == 206;
            long contentLength = body.contentLength();
            long total;
            if (resumed) {
                long rangeTotal = parseContentRangeTotal(response.header("Content-Range"));
                total = rangeTotal >= 0 ? rangeTotal
                        : (contentLength >= 0 ? contentLength + offset : -1);
            } else {
                total = contentLength;
            }
            mTotalBytes = total;
            mCurrentBytes = resumed ? offset : 0;
            mSent = 0;
            mLastProgressAt = 0;
            mLastProgressBytes = mCurrentBytes;
            long current = mCurrentBytes;
            OutputStream out = new FileOutputStream(file, resumed);
            try {
                InputStream in = body.byteStream();
                byte[] buffer = new byte[IO_BUFFER_SIZE];
                while (true) {
                    int n = in.read(buffer);
                    if (n < 0) {
                        break;
                    }
                    if (n > 0) {
                        out.write(buffer, 0, n);
                        current += n;
                        mCurrentBytes = current;
                        reportProgress(current, total);
                    }
                }
                out.flush();
            } finally {
                closeQuietly(out);
            }
            if (total >= 0 && current < total) {
                throw new IOException("连接提前断开: " + current + "/" + total);
            }
            if (mState.compareAndSet(RUNNING, COMPLETED)) {
                notifyComplete(mFilePath, code);
            } else {
                finishFromState();
            }
        } finally {
            response.close();
        }
    }
    private void executeUpload() throws IOException {
        if (mState.get() != RUNNING) {
            throw new IOException("aborted");
        }
        File file = new File(mFilePath);
        MediaType mediaType = mContentType != null ? MediaType.parse(mContentType) : null;
        RequestBody rawBody;
        if (mFormFields.isEmpty()) {
            rawBody = RequestBody.create(mediaType, file);
        } else {
            MultipartBody.Builder builder = new MultipartBody.Builder().setType(MultipartBody.FORM);
            for (String[] field : mFormFields) {
                builder.addFormDataPart(field[0], field[1]);
            }
            builder.addFormDataPart(mFileField, file.getName(), RequestBody.create(mediaType, file));
            rawBody = builder.build();
        }
        long total = rawBody.contentLength();
        mTotalBytes = total;
        mCurrentBytes = 0;
        mSent = 0;
        mLastProgressAt = 0;
        mLastProgressBytes = 0;
        Request.Builder rb = new Request.Builder().url(mUrl).method(mMethod, new ProgressRequestBody(rawBody));
        applyHeaders(rb);
        Call call = mClient.newCall(rb.build());
        mCall = call;
        Response response = call.execute();
        try {
            int code = response.code();
            ResponseBody body = response.body();
            String text = body != null ? body.string() : "";
            if (code >= 200 && code < 300) {
                if (mState.compareAndSet(RUNNING, COMPLETED)) {
                    notifyComplete(text, code);
                } else {
                    finishFromState();
                }
            } else {
                throw new IOException("HTTP " + code + ": " + truncate(text));
            }
        } finally {
            response.close();
        }
    }
    private void applyHeaders(Request.Builder rb) {
        for (String[] header : mHeaders) {
            rb.addHeader(header[0], header[1]);
        }
    }
    private OkHttpClient buildClient() {
        if (mProxyHost == null || mProxyHost.trim().isEmpty()
                || mProxyPort <= 0 || mProxyPort > 65535) {
            return BASE_CLIENT;
        }
        Proxy.Type type = Proxy.Type.HTTP;
        String t = mProxyType.trim();
        if ("SOCKS".equalsIgnoreCase(t) || "SOCKS4".equalsIgnoreCase(t)
                || "SOCKS5".equalsIgnoreCase(t)) {
            type = Proxy.Type.SOCKS;
        }
        OkHttpClient.Builder builder = BASE_CLIENT.newBuilder()
                .proxy(new Proxy(type, new InetSocketAddress(mProxyHost.trim(), mProxyPort)));
        if (mProxyUser != null && mProxyPassword != null && !mProxyUser.trim().isEmpty()) {
            final String credential = Credentials.basic(mProxyUser, mProxyPassword);
            builder.proxyAuthenticator(new Authenticator() {
                @Override
                public Request authenticate(Route route, Response response) {
                    if (response.request().header("Proxy-Authorization") != null) {
                        return null;
                    }
                    return response.request().newBuilder()
                            .header("Proxy-Authorization", credential)
                            .build();
                }
            });
        }
        return builder.build();
    }
    private final class ProgressRequestBody extends RequestBody {
        private final RequestBody mDelegate;
        ProgressRequestBody(RequestBody delegate) {
            mDelegate = delegate;
        }
        @Override
        public MediaType contentType() {
            return mDelegate.contentType();
        }
        @Override
        public long contentLength() throws IOException {
            return mDelegate.contentLength();
        }
        @Override
        public void writeTo(BufferedSink sink) throws IOException {
            CountingSink counting = new CountingSink(sink);
            BufferedSink buffered = Okio.buffer(counting);
            mDelegate.writeTo(buffered);
            buffered.flush();
        }
    }
    private final class CountingSink implements Sink {
        private final Sink mDelegate;
        CountingSink(Sink delegate) {
            mDelegate = delegate;
        }
        @Override
        public void write(Buffer source, long byteCount) throws IOException {
            mDelegate.write(source, byteCount);
            mSent += byteCount;
            mCurrentBytes = mSent;
            reportProgress(mSent, mTotalBytes);
        }
        @Override
        public void flush() throws IOException {
            mDelegate.flush();
        }
        @Override
        public Timeout timeout() {
            return mDelegate.timeout();
        }
        @Override
        public void close() throws IOException {
            mDelegate.close();
        }
    }
    private void reportProgress(long current, long total) {
        long now = SystemClock.elapsedRealtime();
        boolean last = total >= 0 && current >= total;
        if (!last && now - mLastProgressAt < mProgressIntervalMs) {
            return;
        }
        long elapsed = now - mLastProgressAt;
        long speed = elapsed > 0 ? (current - mLastProgressBytes) * 1000L / elapsed : 0;
        if (speed < 0) {
            speed = 0;
        }
        mLastProgressAt = now;
        mLastProgressBytes = current;
        notifyProgress(current, total, speed);
    }
    private static long parseContentRangeTotal(String value) {
        if (value == null) {
            return -1;
        }
        int slash = value.lastIndexOf('/');
        if (slash < 0) {
            return -1;
        }
        String total = value.substring(slash + 1).trim();
        if ("*".equals(total)) {
            return -1;
        }
        try {
            return Long.parseLong(total);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
    private static String truncate(String text) {
        if (text == null) {
            return "";
        }
        String t = text.trim();
        if (t.length() > MAX_ERROR_BODY) {
            return t.substring(0, MAX_ERROR_BODY) + "...";
        }
        return t.isEmpty() ? "(空响应体)" : t;
    }
    private static void closeQuietly(OutputStream out) {
        try {
            if (out != null) {
                out.close();
            }
        } catch (IOException ignored) {
        }
    }
    private void notifyStart() {
        final Listener l = mListener;
        if (l == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    l.onStart();
                } catch (Throwable t) {
                    Log.w(TAG, "onStart", t);
                }
            }
        });
    }
    private void notifyRetry(final int attempt) {
        final Listener l = mListener;
        if (l == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    l.onRetry(attempt);
                } catch (Throwable t) {
                    Log.w(TAG, "onRetry", t);
                }
            }
        });
    }
    private void notifyProgress(final long current, final long total, final long speed) {
        final Listener l = mListener;
        if (l == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    l.onProgress(current, total, speed);
                } catch (Throwable t) {
                    Log.w(TAG, "onProgress", t);
                }
            }
        });
    }
    private void notifyComplete(final String result, final int code) {
        final Listener l = mListener;
        if (l == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    l.onComplete(result, code);
                } catch (Throwable t) {
                    Log.w(TAG, "onComplete", t);
                }
            }
        });
    }
    private void notifyError(final String message) {
        final Listener l = mListener;
        if (l == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    l.onError(message);
                } catch (Throwable t) {
                    Log.w(TAG, "onError", t);
                }
            }
        });
    }
    private void notifyPaused() {
        final Listener l = mListener;
        if (l == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    l.onPause();
                } catch (Throwable t) {
                    Log.w(TAG, "onPause", t);
                }
            }
        });
    }
    private void notifyResumed() {
        final Listener l = mListener;
        if (l == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    l.onResume();
                } catch (Throwable t) {
                    Log.w(TAG, "onResume", t);
                }
            }
        });
    }
    private void notifyCancelled() {
        final Listener l = mListener;
        if (l == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    l.onCancel();
                } catch (Throwable t) {
                    Log.w(TAG, "onCancel", t);
                }
            }
        });
    }
}
