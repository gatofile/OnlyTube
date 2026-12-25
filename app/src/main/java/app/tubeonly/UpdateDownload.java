package app.tubeonly;

import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.IntConsumer;

/** Stream to disk, reporting progress without keeping an APK in memory. */
final class UpdateDownload {
    private static final long LIMIT = 512L * 1024 * 1024;
    private static final int TRIES = 5;

    /** The server has nothing after what is saved, or what is saved is not the start of this file. */
    static final class StartOver extends IOException {}

    /** range is the Content-Range of a partial answer, or null when the whole file is sent. */
    record Answer(InputStream input, long length, String range, Runnable close) {}

    interface Source { Answer open(long from) throws IOException; }

    /** Goes on from what part holds, and keeps it when the connection is lost, for the next try. */
    static void resume(File part, String expected, Source source, IntConsumer progress, long pause) throws IOException {
        if (expected == null || !expected.matches("[a-f0-9]{64}")) throw new IOException("Invalid download metadata");
        boolean startedOver = false;
        for (int failed = 0;;) {
            long before = part.length();
            try {
                once(part, expected, source, progress);
                return;
            } catch (StartOver error) {
                // Only a file that was put together from several tries deserves a clean one.
                if (part.exists() && !part.delete() || before == 0 || startedOver) throw error;
                startedOver = true;
            } catch (IOException error) {
                if (Thread.currentThread().isInterrupted()) throw error;
                failed = part.length() > before ? 1 : failed + 1;
                if (failed >= TRIES) throw error;
                try { Thread.sleep(pause << (failed - 1)); }
                catch (InterruptedException stop) {
                    Thread.currentThread().interrupt();
                    throw new InterruptedIOException();
                }
            }
        }
    }

    private static void once(File part, String expected, Source source, IntConsumer progress) throws IOException {
        MessageDigest sha = sha256();
        byte[] buffer = new byte[65536];
        long count = 0;
        if (part.length() > LIMIT) throw new StartOver();
        if (part.isFile()) try (InputStream saved = new FileInputStream(part)) {
            for (int n; (n = saved.read(buffer)) != -1; count += n) sha.update(buffer, 0, n);
        }
        // Everything had arrived, and only the end of the work was cut off.
        if (count > 0 && hex(copyOf(sha)).equals(expected)) return;
        Answer answer = source.open(count);
        try (InputStream input = answer.input()) {
            if (answer.range() == null) {
                count = 0;
                sha.reset();
            } else if (!answer.range().startsWith("bytes " + count + "-")) throw new StartOver();
            long size = answer.length() < 0 ? -1 : count + answer.length();
            if (size > LIMIT) throw new IOException("Download too large");
            int previous = -1;
            try (OutputStream output = new FileOutputStream(part, count > 0)) {
                for (int n; (n = input.read(buffer)) != -1;) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    count += n;
                    if (count > LIMIT) throw new StartOver();
                    sha.update(buffer, 0, n);
                    output.write(buffer, 0, n);
                    int percent = size > 0 ? (int)(100 * count / size) : -2 - (int)(count >> 20);
                    if (percent != previous) progress.accept(percent);
                    previous = percent;
                }
            }
            if (count == 0 || size >= 0 && count < size) throw new IOException("Incomplete APK");
            if (!hex(sha).equals(expected)) throw new StartOver();
        } finally { answer.close().run(); }
    }

    private static MessageDigest sha256() throws IOException {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IOException(e); }
    }

    private static MessageDigest copyOf(MessageDigest sha) throws IOException {
        try { return (MessageDigest)sha.clone(); }
        catch (CloneNotSupportedException e) { throw new IOException(e); }
    }

    private static String hex(MessageDigest sha) {
        StringBuilder text = new StringBuilder();
        for (byte b : sha.digest()) text.append(Integer.toHexString((b & 255) + 256).substring(1));
        return text.toString();
    }

    static void copy(InputStream input, OutputStream output, long size, String expected,
                     IntConsumer progress) throws IOException {
        if (size > LIMIT || expected == null || !expected.matches("[a-f0-9]{64}"))
            throw new IOException("Invalid download metadata");
        MessageDigest sha = sha256();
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
        if (!expected.equals(hex(sha))) throw new IOException("APK checksum mismatch");
    }
}
