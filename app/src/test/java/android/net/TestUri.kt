package android.net

/**
 * Minimal [Uri] for plain JVM unit tests. The android.jar stubs return null
 * for `Uri.EMPTY` / `Uri.parse`, and Uri's constructor is package-private, so
 * this lives in `android.net` to extend it. Only the scheme is meaningful.
 */
class TestUri(private val scheme: String? = "content") : Uri() {
    override fun isHierarchical() = true
    override fun isRelative() = scheme == null
    override fun getScheme() = scheme
    override fun getSchemeSpecificPart(): String? = null
    override fun getEncodedSchemeSpecificPart(): String? = null
    override fun getAuthority(): String? = null
    override fun getEncodedAuthority(): String? = null
    override fun getUserInfo(): String? = null
    override fun getEncodedUserInfo(): String? = null
    override fun getHost(): String? = null
    override fun getPort() = -1
    override fun getPath(): String? = null
    override fun getEncodedPath(): String? = null
    override fun getQuery(): String? = null
    override fun getEncodedQuery(): String? = null
    override fun getFragment(): String? = null
    override fun getEncodedFragment(): String? = null
    override fun getPathSegments(): List<String> = emptyList()
    override fun getLastPathSegment(): String? = null
    override fun toString() = "$scheme://test"
    override fun buildUpon(): Builder = throw UnsupportedOperationException()
    override fun describeContents() = 0
    override fun writeToParcel(dest: android.os.Parcel, flags: Int) = Unit
}
