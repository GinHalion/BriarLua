package com.androlua;
import android.util.Log;
import android.webkit.MimeTypeMap;
import com.androlua.util.AsyncTaskX;
import com.luajava.LuaException;
import com.luajava.LuaObject;
import com.luajava.LuaString;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.nio.charset.Charset;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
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
import okio.ForwardingSink;
import okio.Okio;
import okio.Sink;
public class Http {
    private static HashMap<String, String> sHeader;
    private static volatile OkHttpClient sClient;
    private static final Object sClientLock = new Object();
    private static volatile int sConnectTimeout = 30000;
    private static volatile int sReadTimeout = 0;
    private static volatile int sWriteTimeout = 0;
    private static volatile Proxy sProxy;
    private static volatile String sProxyUser;
    private static volatile String sProxyPassword;
    private static final X509TrustManager TRUST_ALL = new X509TrustManager() {
        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        }
        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        }
        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    };
    static {
        try {
            SSLContext sslcontext = SSLContext.getInstance("SSL");
            sslcontext.init(null, new TrustManager[]{TRUST_ALL}, new SecureRandom());
            HostnameVerifier ignoreHostnameVerifier = new HostnameVerifier() {
                public boolean verify(String s, SSLSession sslsession) {
                    return true;
                }
            };
            HttpsURLConnection.setDefaultHostnameVerifier(ignoreHostnameVerifier);
            HttpsURLConnection.setDefaultSSLSocketFactory(sslcontext.getSocketFactory());
        } catch (NoSuchAlgorithmException | KeyManagementException e) {
            e.printStackTrace();
        }
    }
    public static void setHeader(HashMap<String, String> header) {
        sHeader = header;
    }
    public static void setUserAgent(String userAgent) {
        if (sHeader == null)
            sHeader = new HashMap<>();
        sHeader.put("User-Agent", userAgent);
    }
    public static void setReferer(String referer) {
        if (sHeader == null)
            sHeader = new HashMap<>();
        sHeader.put("Referer", referer);
    }
    public static void setCookie(String cookie) {
        if (sHeader == null)
            sHeader = new HashMap<>();
        sHeader.put("Cookie", cookie);
    }
    public static HashMap<String, String> getHeader() {
        return sHeader;
    }
    public static void setTimeout(int connectTimeout, int readTimeout) {
        sConnectTimeout = connectTimeout;
        sReadTimeout = readTimeout;
        sWriteTimeout = readTimeout;
        resetClient();
    }
    public static void setProxy(String host, int port) {
        setProxy(host, port, null);
    }
    public static void setProxy(String host, int port, String type) {
        if (host == null) {
            sProxy = null;
        } else if ("SOCKS".equalsIgnoreCase(type)) {
            sProxy = new Proxy(Proxy.Type.SOCKS, new InetSocketAddress(host, port));
        } else {
            sProxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress(host, port));
        }
        resetClient();
    }
    public static void setProxyAuth(String user, String password) {
        sProxyUser = user;
        sProxyPassword = password;
        resetClient();
    }
    private static void resetClient() {
        synchronized (sClientLock) {
            sClient = null;
        }
    }
    static OkHttpClient getClient() {
        OkHttpClient c = sClient;
        if (c != null)
            return c;
        synchronized (sClientLock) {
            c = sClient;
            if (c == null) {
                c = buildClient();
                sClient = c;
            }
            return c;
        }
    }
    private static OkHttpClient buildClient() {
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[]{TRUST_ALL}, new SecureRandom());
            SSLSocketFactory factory = context.getSocketFactory();
            OkHttpClient.Builder builder = new OkHttpClient.Builder()
                    .connectTimeout(sConnectTimeout, TimeUnit.MILLISECONDS)
                    .readTimeout(sReadTimeout, TimeUnit.MILLISECONDS)
                    .writeTimeout(sWriteTimeout, TimeUnit.MILLISECONDS)
                    .sslSocketFactory(factory, TRUST_ALL)
                    .hostnameVerifier(new HostnameVerifier() {
                        @Override
                        public boolean verify(String hostname, SSLSession session) {
                            return true;
                        }
                    });
            if (sProxy != null) {
                builder.proxy(sProxy);
                if (sProxyUser != null && sProxyPassword != null) {
                    final String credential = Credentials.basic(sProxyUser, sProxyPassword);
                    builder.proxyAuthenticator(new Authenticator() {
                        @Override
                        public Request authenticate(Route route, Response response) {
                            if (response.request().header("Proxy-Authorization") != null)
                                return null;
                            return response.request().newBuilder()
                                    .header("Proxy-Authorization", credential)
                                    .build();
                        }
                    });
                }
            }
            return builder.build();
        } catch (NoSuchAlgorithmException | KeyManagementException e) {
            e.printStackTrace();
            return new OkHttpClient.Builder().build();
        }
    }
    public static HttpTask get(String url, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "GET", null, null, null, callback);
        task.execute();
        return task;
    }
    public static HttpTask get(String url, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "GET", null, null, header, callback);
        task.execute();
        return task;
    }
    public static HttpTask get(String url, String cookie, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = cookie != null && cookie.matches("[\\w\\-\\.:]+") && Charset.isSupported(cookie) ? new HttpTask(url, "GET", null, cookie, header, callback) : new HttpTask(url, "GET", cookie, null, header, callback);
        task.execute();
        return task;
    }
    public static HttpTask get(String url, String cookie, LuaObject callback) {
        Http.HttpTask task = cookie != null && cookie.matches("[\\w\\-\\.:]+") && Charset.isSupported(cookie) ? new HttpTask(url, "GET", null, cookie, null, callback) : new HttpTask(url, "GET", cookie, null, null, callback);
        task.execute();
        return task;
    }
    public static HttpTask get(String url, String cookie, String charset, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "GET", cookie, charset, null, callback);
        task.execute();
        return task;
    }
    public static HttpTask get(String url, String cookie, String charset, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "GET", cookie, charset, header, callback);
        task.execute();
        return task;
    }
    public static HttpTask download(String url, String data, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "GET", null, null, null, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask download(String url, String data, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "GET", null, null, header, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask download(String url, String data, String cookie, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "GET", cookie, null, null, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask download(String url, String data, String cookie, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "GET", cookie, null, header, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask download(String url, String data, HashMap<String, String> header, LuaObject callback, LuaObject progress) {
        Http.HttpTask task = new HttpTask(url, "GET", null, null, header, callback);
        task.setProgressCallback(progress);
        task.execute(data);
        return task;
    }
    public static HttpTask delete(String url, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "DELETE", null, null, null, callback);
        task.execute();
        return task;
    }
    public static HttpTask delete(String url, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "DELETE", null, null, header, callback);
        task.execute();
        return task;
    }
    public static HttpTask delete(String url, String cookie, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = cookie != null && cookie.matches("[\\w\\-\\.:]+") && Charset.isSupported(cookie) ? new HttpTask(url, "DELETE", null, cookie, header, callback) : new HttpTask(url, "DELETE", cookie, null, header, callback);
        task.execute();
        return task;
    }
    public static HttpTask delete(String url, String cookie, LuaObject callback) {
        Http.HttpTask task = cookie != null && cookie.matches("[\\w\\-\\.:]+") && Charset.isSupported(cookie) ? new HttpTask(url, "DELETE", null, cookie, null, callback) : new HttpTask(url, "DELETE", cookie, null, null, callback);
        task.execute();
        return task;
    }
    public static HttpTask delete(String url, String cookie, String charset, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "DELETE", cookie, charset, null, callback);
        task.execute();
        return task;
    }
    public static HttpTask delete(String url, String cookie, String charset, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "DELETE", cookie, charset, header, callback);
        task.execute();
        return task;
    }
    public static HttpTask post(String url, String data, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "POST", null, null, null, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask post(String url, String data, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "POST", null, null, header, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask post(String url, String data, String cookie, LuaObject callback) {
        Http.HttpTask task = cookie != null && cookie.matches("[\\w\\-\\.:]+") && Charset.isSupported(cookie) ? new HttpTask(url, "POST", null, cookie, null, callback) : new HttpTask(url, "POST", cookie, null, null, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask post(String url, String data, String cookie, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = cookie != null && cookie.matches("[\\w\\-\\.:]+") && Charset.isSupported(cookie) ? new HttpTask(url, "POST", null, cookie, header, callback) : new HttpTask(url, "POST", cookie, null, header, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask post(String url, String data, String cookie, String charset, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "POST", cookie, charset, null, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask post(String url, String data, String cookie, String charset, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "POST", cookie, charset, header, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask post(String url, String data, HashMap<String, String> header, LuaObject callback, LuaObject progress) {
        Http.HttpTask task = new HttpTask(url, "POST", null, null, header, callback);
        task.setProgressCallback(progress);
        task.execute(data);
        return task;
    }
    public static HttpTask post(String url, HashMap<String, String> data, LuaObject callback) {
        return post(url, formatMap(data), callback);
    }
    public static HttpTask post(String url, HashMap<String, String> data, String cookie, LuaObject callback) {
        return post(url, formatMap(data), cookie, callback);
    }
    public static HttpTask post(String url, HashMap<String, String> data, String cookie, HashMap<String, String> header, LuaObject callback) {
        return post(url, formatMap(data), cookie, header, callback);
    }
    public static HttpTask post(String url, HashMap<String, String> data, String cookie, String charset, LuaObject callback) {
        return post(url, formatMap(data), cookie, charset, callback);
    }
    public static HttpTask post(String url, HashMap<String, String> data, String cookie, String charset, HashMap<String, String> header, LuaObject callback) {
        return post(url, formatMap(data), cookie, charset, header, callback);
    }
    private static String formatMap(HashMap<String, String> data) {
        StringBuilder buf = new StringBuilder();
        for (Map.Entry<String, String> entry : data.entrySet()) {
            buf.append(entry.getKey()).append("=").append(entry.getValue()).append("&");
        }
        if (!data.isEmpty())
            buf.deleteCharAt(buf.length() - 1);
        return buf.toString();
    }
    public static HttpTask post(String url, HashMap<String, String> data, HashMap<String, String> file, LuaObject callback) {
        return post(url, data, file, null, null, null, callback);
    }
    public static HttpTask post(String url, HashMap<String, String> data, HashMap<String, String> file, String cookie, LuaObject callback) {
        return post(url, data, file, cookie, new HashMap<String, String>(), callback);
    }
    public static HttpTask post(String url, HashMap<String, String> data, HashMap<String, String> file, HashMap<String, String> header, LuaObject callback) {
        return post(url, data, file, null, header, callback);
    }
    public static HttpTask post(String url, HashMap<String, String> data, HashMap<String, String> file, String cookie, HashMap<String, String> header, LuaObject callback) {
        return cookie != null && cookie.matches("[\\w\\-\\.:]+") && Charset.isSupported(cookie) ? post(url, data, file, cookie, null, header, callback) : post(url, data, file, null, cookie, header, callback);
    }
    public static HttpTask post(String url, HashMap<String, String> data, HashMap<String, String> file, String cookie, String charset, LuaObject callback) {
        return post(url, data, file, cookie, charset, null, callback);
    }
    public static HttpTask post(String url, HashMap<String, String> data, HashMap<String, String> file, String cookie, String charset, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "POST", cookie, charset, header, callback);
        task.setRequestBody(buildMultipart(data, file, charset));
        task.execute();
        return task;
    }
    public static HttpTask post(String url, HashMap<String, String> data, HashMap<String, String> file, HashMap<String, String> header, LuaObject callback, LuaObject progress) {
        Http.HttpTask task = new HttpTask(url, "POST", null, null, header, callback);
        task.setRequestBody(buildMultipart(data, file, null));
        task.setProgressCallback(progress);
        task.execute();
        return task;
    }
    private static String getType(String file) {
        int lastDot = file.lastIndexOf(46);
        if (lastDot >= 0) {
            String extension = file.substring(lastDot + 1);
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
            if (mime != null) {
                return mime;
            }
        }
        return "application/octet-stream";
    }
    private static RequestBody buildMultipart(HashMap<String, String> data, HashMap<String, String> file, String charset) {
        MultipartBody.Builder builder = new MultipartBody.Builder();
        builder.setType(MultipartBody.FORM);
        String cs = charset == null ? "UTF-8" : charset;
        if (data != null) {
            for (Map.Entry<String, String> entry : data.entrySet()) {
                try {
                    builder.addFormDataPart(entry.getKey(), null,
                            RequestBody.create(null, (entry.getValue() == null ? "" : entry.getValue()).getBytes(cs)));
                } catch (UnsupportedEncodingException e) {
                    e.printStackTrace();
                    builder.addFormDataPart(entry.getKey(), entry.getValue() == null ? "" : entry.getValue());
                }
            }
        }
        if (file != null) {
            for (Map.Entry<String, String> entry : file.entrySet()) {
                String path = entry.getValue();
                File f = new File(path);
                builder.addFormDataPart(entry.getKey(), f.getName(),
                        RequestBody.create(MediaType.parse(getType(path)), f));
            }
        }
        return builder.build();
    }
    public static HttpTask put(String url, String data, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "PUT", null, null, null, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask put(String url, String data, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "PUT", null, null, header, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask put(String url, String data, String cookie, LuaObject callback) {
        Http.HttpTask task = cookie != null && cookie.matches("[\\w\\-\\.:]+") && Charset.isSupported(cookie) ? new HttpTask(url, "PUT", null, cookie, null, callback) : new HttpTask(url, "PUT", cookie, null, null, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask put(String url, String data, String cookie, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = cookie != null && cookie.matches("[\\w\\-\\.:]+") && Charset.isSupported(cookie) ? new HttpTask(url, "PUT", null, cookie, header, callback) : new HttpTask(url, "PUT", cookie, null, header, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask put(String url, String data, String cookie, String charset, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "PUT", cookie, charset, null, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask put(String url, String data, String cookie, String charset, HashMap<String, String> header, LuaObject callback) {
        Http.HttpTask task = new HttpTask(url, "PUT", cookie, charset, header, callback);
        task.execute(data);
        return task;
    }
    public static HttpTask upload(String url, String file, LuaObject callback) {
        HashMap<String, String> fileMap = new HashMap<String, String>();
        fileMap.put("file", file);
        return executeUpload(url, null, fileMap, null, null, null, callback, null);
    }
    public static HttpTask upload(String url, String file, LuaObject callback, LuaObject progress) {
        HashMap<String, String> fileMap = new HashMap<String, String>();
        fileMap.put("file", file);
        return executeUpload(url, null, fileMap, null, null, null, callback, progress);
    }
    public static HttpTask upload(String url, HashMap<String, String> file, LuaObject callback) {
        return executeUpload(url, null, file, null, null, null, callback, null);
    }
    public static HttpTask upload(String url, HashMap<String, String> file, LuaObject callback, LuaObject progress) {
        return executeUpload(url, null, file, null, null, null, callback, progress);
    }
    public static HttpTask upload(String url, HashMap<String, String> data, HashMap<String, String> file, LuaObject callback) {
        return executeUpload(url, data, file, null, null, null, callback, null);
    }
    public static HttpTask upload(String url, HashMap<String, String> data, HashMap<String, String> file, HashMap<String, String> header, LuaObject callback) {
        return executeUpload(url, data, file, null, null, header, callback, null);
    }
    public static HttpTask upload(String url, HashMap<String, String> data, HashMap<String, String> file, HashMap<String, String> header, LuaObject callback, LuaObject progress) {
        return executeUpload(url, data, file, null, null, header, callback, progress);
    }
    public static HttpTask upload(String url, HashMap<String, String> data, HashMap<String, String> file, String cookie, String charset, HashMap<String, String> header, LuaObject callback) {
        return executeUpload(url, data, file, cookie, charset, header, callback, null);
    }
    public static HttpTask upload(String url, HashMap<String, String> data, HashMap<String, String> file, String cookie, String charset, HashMap<String, String> header, LuaObject callback, LuaObject progress) {
        return executeUpload(url, data, file, cookie, charset, header, callback, progress);
    }
    private static HttpTask executeUpload(String url, HashMap<String, String> data, HashMap<String, String> file, String cookie, String charset, HashMap<String, String> header, LuaObject callback, LuaObject progress) {
        Http.HttpTask task = new HttpTask(url, "POST", cookie, charset, header, callback);
        task.setRequestBody(buildMultipart(data, file, charset));
        task.setProgressCallback(progress);
        task.execute();
        return task;
    }
    public static class HttpTask extends AsyncTaskX<Object, Object, Object> {
        private static final long PROGRESS_INTERVAL = 150L;
        private static final int IO_BUFFER_SIZE = 8192;
        private final String mUrl;
        private final LuaObject mCallback;
        private volatile LuaObject mProgress;
        private RequestBody mBody;
        private byte[] mData;
        private String mCharset;
        private String mOutCharset;
        private String mCookie;
        private HashMap<String, String> mHeader;
        private final String mMethod;
        private volatile Call mCall;
        private long mLastProgressAt;
        public HttpTask(String url, String method, String cookie, String charset, HashMap<String, String> header, LuaObject callback) {
            mUrl = url;
            mMethod = method;
            mCookie = cookie;
            mCharset = charset;
            mOutCharset = charset;
            mHeader = header;
            mCallback = callback;
            mProgress = null;
        }
        public void setProgressCallback(LuaObject progress) {
            mProgress = progress;
        }
        public HttpTask setRequestBody(RequestBody body) {
            mBody = body;
            return this;
        }
        @Override
        protected Object doInBackground(Object[] p1) {
            try {
                if (mCharset == null)
                    mCharset = "UTF-8";
                Request.Builder builder = new Request.Builder()
                        .url(mUrl)
                        .header("Accept-Language", "zh-cn,zh;q=0.5")
                        .header("Accept-Charset", mCharset);
                if (sHeader != null) {
                    for (Map.Entry<String, String> entry : sHeader.entrySet()) {
                        builder.header(entry.getKey(), entry.getValue());
                    }
                }
                if (mHeader != null) {
                    for (Map.Entry<String, String> entry : mHeader.entrySet()) {
                        builder.header(entry.getKey(), entry.getValue());
                    }
                }
                if (mCookie != null)
                    builder.header("Cookie", mCookie);
                RequestBody body = null;
                if (mBody != null) {
                    body = mBody;
                } else if (!"GET".equals(mMethod) && p1.length != 0) {
                    mData = formatData(p1);
                    body = RequestBody.create(null, mData);
                } else if (("POST".equals(mMethod) || "PUT".equals(mMethod)) && p1.length == 0) {
                    body = RequestBody.create(null, new byte[0]);
                }
                if (body != null)
                    body = new CountingRequestBody(this, body);
                if (body != null && body.contentType() == null && !hasContentTypeHeader())
                    builder.header("Content-Type", "application/x-www-form-urlencoded");
                builder.method(mMethod, body);
                Call call = getClient().newCall(builder.build());
                mCall = call;
                Response response = call.execute();
                try {
                    if ("GET".equals(mMethod) && p1.length != 0) {
                        return saveDownload(response, (String) p1[0]);
                    }
                    return readResponse(response);
                } finally {
                    response.close();
                }
            } catch (Exception e) {
                e.printStackTrace();
                if (isCancelled())
                    return new Object[]{-1, "cancelled"};
                String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                return new Object[]{-1, msg};
            }
        }
        private Object[] saveDownload(Response response, String path) throws IOException {
            File f = new File(path);
            int code = response.code();
            if (code >= 400) {
                response.close();
                throw new IOException("download failed: HTTP " + code + " " + mUrl);
            }
            ResponseBody body = response.body();
            if (body == null) {
                response.close();
                throw new IOException("download failed: empty body " + mUrl);
            }
            File dir = f.getParentFile();
            if (dir != null && !dir.exists())
                dir.mkdirs();
            InputStream is = null;
            OutputStream os = null;
            try {
                long total = body.contentLength();
                long current = 0;
                is = body.byteStream();
                os = new FileOutputStream(f);
                byte[] buf = new byte[IO_BUFFER_SIZE];
                int len;
                while ((len = is.read(buf)) != -1) {
                    if (isCancelled())
                        throw new IOException("cancelled");
                    os.write(buf, 0, len);
                    current += len;
                    maybeProgress(current, total, false);
                }
                os.flush();
                maybeProgress(current, total, true);
                return new Object[]{code, path, response.headers().toMultimap()};
            } catch (IOException e) {
                f.delete();
                throw e;
            } finally {
                if (os != null) try { os.close(); } catch (IOException ignored) { }
                if (is != null) try { is.close(); } catch (IOException ignored) { }
            }
        }
        private Object[] readResponse(Response response) throws IOException {
            int code = response.code();
            Map<String, List<String>> headers = response.headers().toMultimap();
            StringBuilder cok = new StringBuilder();
            for (String s : response.headers().values("Set-Cookie")) {
                cok.append(s).append(";");
            }
            ResponseBody body = response.body();
            byte[] content = body == null ? new byte[0] : body.bytes();
            if (mOutCharset == null) {
                MediaType mediaType = body == null ? null : body.contentType();
                if (mediaType != null && mediaType.charset() != null) {
                    mOutCharset = mediaType.charset().name();
                    mCharset = mOutCharset;
                }
            }
            if (mOutCharset == null)
                return new Object[]{code, new LuaString(content), cok.toString(), headers};
            return new Object[]{code, new String(content, mOutCharset), cok.toString(), headers};
        }
        private byte[] formatData(Object[] p1) throws UnsupportedEncodingException, IOException {
            byte[] bs = null;
            if (p1.length == 1) {
                Object obj = p1[0];
                if (obj instanceof String)
                    bs = ((String) obj).getBytes(mCharset);
                else if (obj != null && obj.getClass().getComponentType() == byte.class)
                    bs = (byte[]) obj;
                else if (obj instanceof File)
                    bs = LuaUtil.readAll(new FileInputStream((File) obj));
                else if (obj instanceof Map)
                    bs = formatData((Map<String, String>) obj);
            }
            return bs;
        }
        private byte[] formatData(Map<String, String> obj) throws UnsupportedEncodingException {
            StringBuilder buf = new StringBuilder();
            Set<Map.Entry<String, String>> entries = obj.entrySet();
            for (Map.Entry<String, String> entry : entries) {
                buf.append(entry.getKey()).append("=").append(entry.getValue()).append("&");
            }
            return buf.toString().getBytes(mCharset);
        }
        private boolean hasContentTypeHeader() {
            return hasContentTypeKey(sHeader) || hasContentTypeKey(mHeader);
        }
        private static boolean hasContentTypeKey(HashMap<String, String> header) {
            if (header == null)
                return false;
            for (String key : header.keySet()) {
                if (key != null && "content-type".equalsIgnoreCase(key))
                    return true;
            }
            return false;
        }
        private void maybeProgress(long current, long total, boolean force) {
            if (mProgress == null)
                return;
            long now = System.nanoTime() / 1000000L;
            if (!force && now - mLastProgressAt < PROGRESS_INTERVAL)
                return;
            mLastProgressAt = now;
            publishProgress(current, total);
        }
        public boolean cancel() {
            Call call = mCall;
            if (call != null)
                call.cancel();
            return super.cancel(true);
        }
        @Override
        protected void onProgressUpdate(Object... values) {
            LuaObject progress = mProgress;
            if (progress == null || values.length < 2)
                return;
            try {
                if (!progress.getLuaState().isClosed())
                    progress.call(values);
            } catch (LuaException | IllegalStateException e) {
                Log.i("lua", "" + e.getMessage());
            }
        }
        @Override
        protected void onPostExecute(Object result) {
            if (isCancelled())
                return;
            try {
                if (mCallback != null && !mCallback.getLuaState().isClosed())
                    mCallback.call((Object[]) result);
            } catch (LuaException | IllegalStateException e) {
                try {
                    if (mCallback != null && !mCallback.getLuaState().isClosed())
                        mCallback.getLuaState().getLuaObject("print").call(e.getMessage());
                } catch (Exception e2) {
                }
                android.util.Log.i("lua", "" + e.getMessage());
            }
        }
    }
    static final class CountingRequestBody extends RequestBody {
        private final HttpTask mTask;
        private final RequestBody mDelegate;
        CountingRequestBody(HttpTask task, RequestBody delegate) {
            mTask = task;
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
            if (mTask.mProgress == null) {
                mDelegate.writeTo(sink);
                return;
            }
            long total = contentLength();
            CountingSink counting = new CountingSink(mTask, sink, total);
            BufferedSink buffered = Okio.buffer(counting);
            mDelegate.writeTo(buffered);
            buffered.emit();
        }
    }
    static final class CountingSink extends ForwardingSink {
        private final HttpTask mTask;
        private final long mTotal;
        private long mWritten;
        CountingSink(HttpTask task, Sink delegate, long total) {
            super(delegate);
            mTask = task;
            mTotal = total;
        }
        @Override
        public void write(Buffer source, long byteCount) throws IOException {
            super.write(source, byteCount);
            mWritten += byteCount;
            mTask.maybeProgress(mWritten, mTotal, mTotal >= 0 && mWritten >= mTotal);
        }
    }
}
