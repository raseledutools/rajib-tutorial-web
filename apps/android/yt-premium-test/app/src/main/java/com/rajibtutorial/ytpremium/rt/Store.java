package com.rajibtutorial.ytpremium.rt;

/** The two things the ported study tools need from Rajib Tutorial's Store. */
final class Store {
    static final String EMBED_ORIGIN = "https://raseledutools.github.io/rajib-tutorial-web/";
    interface Cb<T> { void done(T result, Exception error); }

    static <T> void async(final java.util.concurrent.Callable<T> job, final Cb<T> cb) {
        new Thread(() -> {
            T r = null;
            Exception e = null;
            try { r = job.call(); } catch (Exception ex) { e = ex; }
            final T fr = r;
            final Exception fe = e;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> cb.done(fr, fe));
        }).start();
    }
}
