package app.tubeonly;
import java.io.*;
public final class UpdateDownloadTest {
    private static final String SHA="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    public static void main(String[] args) throws Exception {
        for (String invalid : new String[]{"ab","xyz",""}) {
            try {
                UpdateDownload.copy(new ByteArrayInputStream(invalid.getBytes()),new ByteArrayOutputStream(),3,SHA,p->{});
                throw new AssertionError("Accepted invalid download");
            } catch (IOException expected) {}
        }
        for (long size : new long[]{3,-1}) {
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            UpdateDownload.copy(new ByteArrayInputStream("abc".getBytes()),out,size,SHA,p->{});
            if (!"abc".equals(out.toString())) throw new AssertionError("Download differs");
        }
        System.out.println("PASS: verified, corrupt, incomplete, empty and chunked downloads");
    }
}
