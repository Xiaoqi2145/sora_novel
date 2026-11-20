package com.cyh128.hikari_novel.data.source.remote

/**
 * Headers for the wenku8 *web* endpoints (`www.wenku8.net` / `www.wenku8.cc`).
 *
 * The site sits behind Cloudflare, which does not treat every client the same
 * way. Two things have to match, both measured on a device against
 * `https://www.wenku8.net/checkcode.php` (2026-10-11) using the app's own
 * Dalvik User-Agent:
 *
 * 1. User-Agent. The site serves the official app's Dalvik identity and answers
 *    Cloudflare's challenge to everything else:
 *
 *    | User-Agent                      | result |
 *    | ------------------------------- | ------ |
 *    | `Dalvik/...` (the official app) | 200    |
 *    | Android WebView UA              | 403    |
 *    | Chrome mobile / desktop UA      | 403    |
 *    | `curl/8.0`                      | 403    |
 *
 * 2. `Accept-Encoding`. Cloudflare challenges a request that offers only
 *    `gzip`. This client has no Brotli decoder, so `identity` is the only safe
 *    explicit value:
 *
 *    | Accept-Encoding | result               |
 *    | --------------- | -------------------- |
 *    | `gzip`          | 403 + CF challenge   |
 *    | `br, gzip`      | 200 + Brotli, unreadable here |
 *    | `identity`      | 200                  |
 *
 *    This is why `curl` (which sends no such header by default) reached the site
 *    while the app did not, on the same device, host and User-Agent. The browser
 *    UA the app used to send was a second, independent cause of the same `403`.
 *
 * Both are adaptations to the site's current policy, not a bypass: the site can
 * change the rule at any time. They live here, in one place, so a future change
 * is a one-line edit rather than a hunt through several methods.
 */
object Wenku8Headers {
    const val FALLBACK_HOST = "www.wenku8.net"

    /**
     * The identity the site serves. Same value the app already sends to the
     * `app.wenku8.com` API, so the two halves stay consistent.
     */
    const val USER_AGENT =
        "Dalvik/2.1.0 (Linux; U; Android 15; 23114RD76B Build/AQ3A.240912.001)"

    /**
     * The encoding sent explicitly to the wenku8 web host.
     *
     * This client has no Brotli decoder, so it must not advertise `br`. A lone
     * `gzip` is challenged by the edge and OkHttp's transparent gzip handling
     * would be lost if the header were declared manually. `identity` is the
     * value measured to return 200 reliably on the device.
     */
    const val ACCEPT_ENCODING = "identity"

    /** The only safe explicit encoding for this client. */
    const val FALLBACK_ACCEPT_ENCODING = "identity"

    /**
     * True for the two interchangeable web hosts.
     *
     * Shared so the header, retry and timeout rules all agree on which hosts
     * they apply to instead of each re-declaring the same string pair.
     */
    fun isWebHost(host: String): Boolean =
        host == FALLBACK_HOST || host == "www.wenku8.cc"

    /** The same URL on another web host, used when one host stalls. */
    fun otherWebHost(host: String): String? = when (host) {
        "www.wenku8.net" -> "www.wenku8.cc"
        "www.wenku8.cc" -> "www.wenku8.net"
        else -> null
    }

    /** Hosts allowed to follow the site's HTTP login redirect. */
    fun allowsCleartextRedirect(host: String): Boolean = isWebHost(host)

    fun usesFallbackEncoding(acceptEncoding: String?): Boolean =
        acceptEncoding == FALLBACK_ACCEPT_ENCODING

    /**
     * True for a response that is Cloudflare's challenge page rather than the
     * requested document.
     *
     * A challenge is not an ordinary business error: the body is an HTML
     * interstitial in an unknown encoding, so parsing it only produces a
     * misleading empty result. Callers need to retry with the known-good
     * headers before they ever see the response.
     */
    fun isChallenge(code: Int, cfMitigated: String?, contentType: String?): Boolean =
        code == 403 &&
            (cfMitigated?.equals("challenge", ignoreCase = true) == true ||
                contentType?.contains("text/html", ignoreCase = true) == true)
}
