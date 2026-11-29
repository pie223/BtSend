package io.btsend;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Minimal read-only provider that serves the cached copies to the
 * Bluetooth app, reporting each file's real name, size and type.
 */
public class FilesProvider extends ContentProvider {

    static final String AUTHORITY = "io.btsend.files";
    static final String DIR = "out";

    /**
     * Builds a URI for a cached file. The URI points at the file's own folder
     * and does not contain the file name, so the phone's Bluetooth app can't
     * reject it by looking at the extension in the URI. The real name is
     * still reported through OpenableColumns.DISPLAY_NAME.
     */
    static Uri uriFor(Context context, File file) throws IOException {
        File base = new File(context.getCacheDir(), DIR).getCanonicalFile();
        String path = file.getCanonicalFile().getParent();
        String root = base.getPath() + File.separator;
        if (path == null || !path.startsWith(root)) throw new IOException("Outside cache");
        Uri.Builder b = new Uri.Builder().scheme("content").authority(AUTHORITY);
        for (String seg : path.substring(root.length()).split(File.separator)) {
            b.appendPath(seg);
        }
        return b.build();
    }

    /** Extension added to unsupported files so the phone's Bluetooth accepts them. */
    static String safeSuffixFor(String name) {
        String real = mimeForName(name);
        String send = sendTypeForName(name);
        if (send.equals(real)) return "";
        if (send.equals("text/xml")) return ".xml";
        if (send.equals("text/plain")) return ".txt";
        return ".zip";
    }

    static String mimeForName(String name) {
        if (name != null) {
            int dot = name.lastIndexOf('.');
            if (dot >= 0 && dot < name.length() - 1) {
                String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
                String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                if (mime != null) return mime;
                if (ext.equals("gpx")) return "application/gpx+xml";
                if (ext.equals("kml")) return "application/vnd.google-earth.kml+xml";
                if (ext.equals("kmz")) return "application/vnd.google-earth.kmz";
            }
        }
        return "application/octet-stream";
    }

    /** Types the stock Bluetooth app is willing to send and receive. */
    private static final String[] ALLOWED = {
            "image/", "video/", "audio/",
            "text/plain", "text/html", "text/xml",
            "text/x-vcard", "text/x-vcalendar", "text/calendar",
            "application/zip", "application/pdf", "application/msword",
            "application/vnd.ms-excel", "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.",
            "application/vnd.oasis.opendocument."
    };

    /**
     * The type label sent over Bluetooth. Allowed types are sent as they are;
     * anything else is labelled as a close allowed type (XML-based files as
     * text/xml, text as text/plain, everything else as zip) so the Bluetooth
     * app accepts it. The file name, and so the real extension, is unchanged.
     */
    static String sendTypeForName(String name) {
        String real = mimeForName(name);
        for (String a : ALLOWED) {
            if (a.endsWith("/") || a.endsWith(".") ? real.startsWith(a) : real.equals(a)) {
                return real;
            }
        }
        if (real.contains("xml")) return "text/xml";
        if (real.startsWith("text/")) return "text/plain";
        return "application/zip";
    }

    /** Resolves a URI to the single cached file inside the folder it names. */
    private File fileFor(Uri uri) throws FileNotFoundException {
        List<String> segs = uri.getPathSegments();
        if (segs.isEmpty()) throw new FileNotFoundException();
        try {
            File base = new File(getContext().getCacheDir(), DIR).getCanonicalFile();
            File dir = base;
            for (String s : segs) dir = new File(dir, s);
            dir = dir.getCanonicalFile();
            if (!dir.getPath().startsWith(base.getPath() + File.separator) || !dir.isDirectory()) {
                throw new FileNotFoundException(uri.toString());
            }
            File[] files = dir.listFiles();
            if (files == null || files.length != 1 || !files[0].isFile()) {
                throw new FileNotFoundException(uri.toString());
            }
            return files[0];
        } catch (IOException e) {
            throw new FileNotFoundException(uri.toString());
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        try {
            return sendTypeForName(fileFor(uri).getName());
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        File f;
        try {
            f = fileFor(uri);
        } catch (FileNotFoundException e) {
            return null;
        }
        if (projection == null) {
            projection = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        }
        String[] cols = new String[projection.length];
        Object[] values = new Object[projection.length];
        int n = 0;
        for (String col : projection) {
            if (OpenableColumns.DISPLAY_NAME.equals(col)) {
                cols[n] = col;
                values[n++] = f.getName();
            } else if (OpenableColumns.SIZE.equals(col)) {
                cols[n] = col;
                values[n++] = f.length();
            }
        }
        String[] outCols = new String[n];
        Object[] outVals = new Object[n];
        System.arraycopy(cols, 0, outCols, 0, n);
        System.arraycopy(values, 0, outVals, 0, n);
        MatrixCursor cursor = new MatrixCursor(outCols, 1);
        cursor.addRow(outVals);
        return cursor;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && !mode.equals("r")) {
            throw new FileNotFoundException("Read-only");
        }
        return ParcelFileDescriptor.open(fileFor(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
