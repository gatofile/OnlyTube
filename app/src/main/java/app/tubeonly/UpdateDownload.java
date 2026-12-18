package app.tubeonly;

import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.IntConsumer;

/** Stream to disk, reporting progress without keeping an APK in memory. */
final class UpdateDownload {
    private static final long LIMIT = 512L * 1024 * 1024;

    static void copy(InputStream input, OutputStream output, long size, String expected,
                     IntConsumer progress) throws IOException {
        if (size > LIMIT || expected == null || !expected.matches("[a-f0-9]{64}"))
            throw new IOException("Invalid download metadata");
        MessageDigest sha;
        try { sha = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IOException(e); }
        byte[] buffer = new byte[65536];
        long count = 0;
        int previous = -1;
        for (int n; (n = input.read(buffer)) != -1;) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            count += n;
            if (count > LIMIT) throw new IOException("Download too large");
            sha.update(buffer, 0, n);
            output.write(buffer, 0, n);
            {
                // Chunked responses have no total: report each MiB to let
                // automatic downloads stop on a newly metered connection.
                int percent = size > 0 ? (int)(100 * count / size) : -2 - (int)(count >> 20);
                if (percent != previous) progress.accept(percent);
                previous = percent;
            }
        }
        if (count == 0 || (size >= 0 && count != size)) throw new IOException("Incomplete APK");
        StringBuilder actual = new StringBuilder();
        for (byte b : sha.digest()) actual.append(Integer.toHexString((b & 255) + 256).substring(1));
        if (!expected.contentEquals(actual)) throw new IOException("APK checksum mismatch");
    }
}
