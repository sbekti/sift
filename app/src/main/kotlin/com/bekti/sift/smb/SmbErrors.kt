package com.bekti.sift.smb

import com.bekti.sift.source.SourceError
import com.bekti.sift.source.SourceException
import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMBApiException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** The [SourceError] behind [failure], looking through the exceptions smbj wraps around it. */
fun sourceError(failure: Throwable): SourceError {
    for (cause in generateSequence(failure) { it.cause }) {
        when (cause) {
            is SourceException -> return cause.error

            is SMBApiException -> return statusError(cause.status)

            is UnknownHostException, is ConnectException, is NoRouteToHostException, is SocketTimeoutException ->
                return SourceError.Unreachable
        }
    }
    return SourceError.Unknown
}

private fun statusError(status: NtStatus): SourceError = when (status) {
    NtStatus.STATUS_LOGON_FAILURE,
    NtStatus.STATUS_ACCOUNT_DISABLED,
    NtStatus.STATUS_PASSWORD_EXPIRED,
    NtStatus.STATUS_LOGON_TYPE_NOT_GRANTED -> SourceError.WrongLogin

    NtStatus.STATUS_BAD_NETWORK_NAME -> SourceError.ShareNotFound

    NtStatus.STATUS_OBJECT_NAME_NOT_FOUND,
    NtStatus.STATUS_OBJECT_PATH_NOT_FOUND,
    NtStatus.STATUS_NO_SUCH_FILE,
    NtStatus.STATUS_NOT_A_DIRECTORY -> SourceError.FolderNotFound

    NtStatus.STATUS_ACCESS_DENIED -> SourceError.AccessDenied

    else -> SourceError.Unknown
}

/** Whether the server says the login session behind [failure] ended, so a fresh login may succeed. */
internal fun isSessionExpired(failure: Throwable): Boolean =
    generateSequence(failure) { it.cause }.filterIsInstance<SMBApiException>().any {
        it.status == NtStatus.STATUS_NETWORK_SESSION_EXPIRED || it.status == NtStatus.STATUS_USER_SESSION_DELETED
    }
