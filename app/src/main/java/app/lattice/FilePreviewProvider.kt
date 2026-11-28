package app.lattice

import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import java.io.FileNotFoundException

/** A distinct Android component from the camera provider. Preview copies are
 * immutable to viewers even if a future caller accidentally grants write access. */
class FilePreviewProvider: FileProvider() {
    override fun openFile(uri: Uri,mode: String): ParcelFileDescriptor {
        if(mode != "r") throw FileNotFoundException("Document previews are read-only.")
        return super.openFile(uri,mode) ?: throw FileNotFoundException("Document preview unavailable.")
    }
    override fun delete(uri: Uri,selection: String?,selectionArgs: Array<out String>?): Int =
        throw SecurityException("Document previews are read-only.")
}
