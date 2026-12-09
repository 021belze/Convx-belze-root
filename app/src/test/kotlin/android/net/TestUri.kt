package android.net

import android.os.Parcel
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal class TestUri(private val raw: String) : Uri() {
    private val parsed = raw.toHttpUrlOrNull()

    override fun buildUpon(): Builder = throw UnsupportedOperationException()
    override fun getAuthority(): String? = parsed?.let { if (it.port == 80 || it.port == 443) it.host else "${it.host}:${it.port}" }
    override fun getEncodedAuthority(): String? = getAuthority()
    override fun getEncodedFragment(): String? = parsed?.encodedFragment
    override fun getEncodedPath(): String? = parsed?.encodedPath
    override fun getEncodedQuery(): String? = parsed?.encodedQuery
    override fun getEncodedSchemeSpecificPart(): String = raw.substringAfter(":", raw)
    override fun getEncodedUserInfo(): String? = null
    override fun getFragment(): String? = parsed?.fragment
    override fun getHost(): String? = parsed?.host
    override fun getLastPathSegment(): String? = parsed?.pathSegments?.lastOrNull()
    override fun getPath(): String? = parsed?.encodedPath
    override fun getPathSegments(): MutableList<String> = parsed?.pathSegments?.toMutableList() ?: mutableListOf()
    override fun getPort(): Int = parsed?.port ?: -1
    override fun getQuery(): String? = parsed?.query
    override fun getScheme(): String? = parsed?.scheme
    override fun getSchemeSpecificPart(): String = raw.substringAfter(":", raw)
    override fun getUserInfo(): String? = null
    override fun isHierarchical(): Boolean = true
    override fun isRelative(): Boolean = parsed == null
    override fun toString(): String = raw
    override fun describeContents(): Int = 0
    override fun writeToParcel(dest: Parcel, flags: Int) {}
}
