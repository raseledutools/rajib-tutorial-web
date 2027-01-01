package com.rajibtutorial.ytpremium.rt;

/** The two things the ported study tools need from Rajib Tutorial's Store. */
final class Store {
    static final String EMBED_ORIGIN = "https://raseledutools.github.io/rajib-tutorial-web/";
    static void async(Runnable r) { new Thread(r).start(); }
}
