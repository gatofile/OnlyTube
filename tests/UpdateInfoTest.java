package app.tubeonly;

public final class UpdateInfoTest {
    private static final String PKG="app.onlytube", REPO="OnlyTube", VERSION="1.6.0";
    private static final String URL="https://github.com/gatofile/"+REPO+"/releases/download/v"+VERSION+"/"+REPO+"-"+VERSION+".apk";
    private static final String SHA="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static int cases;
    private static UpdateInfo validate(long installed, long code, String version, String url, String pkg) throws Exception {
        cases++;
        return UpdateInfo.validate(pkg,REPO,PKG,installed,code,version,url,SHA);
    }
    private static void reject(long code,String name,String url,String pkg) throws Exception {
        try { validate(1,code,name,url,pkg); throw new AssertionError("Accepted invalid release: "+url); }
        catch(java.io.IOException expected) { }
    }
    private static void checkResume() throws Exception {
        byte[] file=new byte[300_000];
        new java.util.Random(1).nextBytes(file);
        StringBuilder sha=new StringBuilder();
        for (byte b:java.security.MessageDigest.getInstance("SHA-256").digest(file)) sha.append(String.format("%02x",b));
        java.io.File part=java.io.File.createTempFile("onlytube",".part");
        java.util.List<Long> asked=new java.util.ArrayList<>();
        // The connection drops after every 100 kB; each try asks only for the rest.
        UpdateDownload.Source drops=from->{
            asked.add(from);
            int start=(int)from, end=Math.min(file.length,start+100_000);
            return new UpdateDownload.Answer(new java.io.ByteArrayInputStream(file,start,end-start),file.length-start,
                from>0 ? "bytes "+from+"-"+(file.length-1)+"/"+file.length : null,()->{});
        };
        java.util.List<Integer> shown=new java.util.ArrayList<>();
        UpdateDownload.resume(part,sha.toString(),drops,shown::add,1);
        same(part,file);
        if (!asked.equals(java.util.List.of(0L,100_000L,200_000L)) || shown.get(shown.size()-1)!=100)
            throw new AssertionError("Did not go on from what was saved: "+asked+" "+shown);
        // All there already: nothing is asked for.
        asked.clear();
        UpdateDownload.resume(part,sha.toString(),drops,p->{},1);
        if (!asked.isEmpty()) throw new AssertionError("Downloaded a finished file again");
        // A server that sends everything again, and a saved part of another file.
        UpdateDownload.Source whole=from->new UpdateDownload.Answer(new java.io.ByteArrayInputStream(file),file.length,null,()->{});
        java.nio.file.Files.write(part.toPath(),new byte[5000]);
        UpdateDownload.resume(part,sha.toString(),whole,p->{},1);
        same(part,file);
        java.nio.file.Files.write(part.toPath(),new byte[5000]);
        UpdateDownload.resume(part,sha.toString(),drops,p->{},1);
        same(part,file);
        java.nio.file.Files.write(part.toPath(),new byte[5000]);
        UpdateDownload.resume(part,sha.toString(),from->{ if (from>0) throw new UpdateDownload.StartOver(); return whole.open(0); },p->{},1);
        same(part,file);
        // No connection at all: what is saved stays for the next time.
        java.nio.file.Files.write(part.toPath(),java.util.Arrays.copyOf(file,7000));
        int[] tries={0};
        try {
            UpdateDownload.resume(part,sha.toString(),from->{ tries[0]++; throw new java.net.UnknownHostException(); },p->{},1);
            throw new AssertionError();
        } catch (java.net.UnknownHostException expected) {}
        if (tries[0]!=5 || part.length()!=7000) throw new AssertionError("Lost the saved part");
        // A wrong file is never accepted, nor kept.
        try {
            UpdateDownload.resume(part,"0".repeat(64),whole,p->{},1);
            throw new AssertionError();
        } catch (UpdateDownload.StartOver expected) {}
        if (part.exists()) throw new AssertionError("Kept a wrong file");
    }

    private static void same(java.io.File part, byte[] file) throws java.io.IOException {
        if (!java.util.Arrays.equals(java.nio.file.Files.readAllBytes(part.toPath()),file)) throw new AssertionError("Damaged download");
    }

    public static void main(String[] args) throws Exception {
        if(validate(1,2,VERSION,URL,PKG)==null)throw new AssertionError("New release was ignored");
        if(validate(2,2,VERSION,URL,PKG)!=null)throw new AssertionError("Equal version prompted");
        if(validate(3,2,VERSION,URL,PKG)!=null)throw new AssertionError("Downgrade prompted");
        reject(2,VERSION,URL.replace("https:","http:"),PKG);
        reject(2,VERSION,URL.replace("github.com","github.com.evil.example"),PKG);
        reject(2,VERSION,URL.replace("gatofile","other-owner"),PKG);
        reject(2,VERSION,URL.replace("/"+REPO+"/","/OtherApp/"),PKG);
        reject(2,VERSION,URL+"?download=1",PKG);
        reject(2,VERSION,URL+"#fragment",PKG);
        reject(2,VERSION,URL.replace("github.com","name@github.com"),PKG);
        reject(2,VERSION,URL.replace("github.com","github.com:443"),PKG);
        reject(2,VERSION,URL.replace(".apk",".zip"),PKG);
        reject(2,VERSION,URL.replace("/v"+VERSION+"/","/v0.0.1/"),PKG);
        reject(2,"New version\nDownload now",URL,PKG);
        reject(0,VERSION,URL,PKG);
        reject(Long.MAX_VALUE,VERSION,URL,PKG);
        reject(2,VERSION,URL,"app.different");
        // This beta, offered to 1.7.4 only when betas are on.
        String betaName="1.8.20261225.001b";
        UpdateInfo beta=validate(14,15,betaName,URL.replace(VERSION,betaName),PKG).asPrerelease().withNotes(" New\u0007 things\r\nMore ");
        UpdateInfo stable=validate(13,14,"1.7.4",URL.replace(VERSION,"1.7.4"),PKG), later=validate(15,16,"1.8.0",URL.replace(VERSION,"1.8.0"),PKG);
        if (!beta.prerelease || stable.prerelease || !betaName.equals(beta.versionName) || !"New  things\nMore".equals(beta.notes) ||
            UpdateInfo.newest(stable,beta,true)!=beta || UpdateInfo.newest(stable,beta,false)!=stable ||
            UpdateInfo.newest(null,beta,false)!=null || UpdateInfo.newest(later,beta,true)!=later)
            throw new AssertionError("Beta selection failed");
        // The stable 1.8.20261226.007 reaches 1.7.4 and its own betas, whether betas are on or off.
        String last="1.8.20261226.007b", stableName="1.8.20261226.007";
        UpdateInfo lastBeta=validate(14,28,last,URL.replace(VERSION,last),PKG).asPrerelease();
        for (long installed:new long[]{14,16,27,28}) {
            UpdateInfo found=validate(installed,29,stableName,URL.replace(VERSION,stableName),PKG);
            if (found==null || found.prerelease || UpdateInfo.newest(found,null,true)!=found || UpdateInfo.newest(found,lastBeta,true)!=found ||
                UpdateInfo.newest(found,lastBeta,false)!=found) throw new AssertionError("The stable version does not reach "+installed);
        }
        // The stable 1.8.20261227.001 reaches the stable version before it and its own beta.
        String newer="1.8.20261227.001", newerBeta=newer+"b";
        UpdateInfo itsBeta=validate(29,30,newerBeta,URL.replace(VERSION,newerBeta),PKG).asPrerelease();
        for (long installed:new long[]{29,30}) {
            UpdateInfo found=validate(installed,31,newer,URL.replace(VERSION,newer),PKG);
            if (found==null || found.prerelease || UpdateInfo.newest(found,itsBeta,true)!=found || UpdateInfo.newest(found,itsBeta,false)!=found)
                throw new AssertionError("The stable version does not reach "+installed);
        }
        if (validate(15,15,betaName,URL.replace(VERSION,betaName),PKG)!=null) throw new AssertionError("Installed beta prompted again");
        if (stable.withNotes(null).notes.length()!=0 || stable.withNotes("a".repeat(9000)).notes.length()>1501) throw new AssertionError("Notes are not limited");
        reject(2,"1.8.0.3.4",URL.replace(VERSION,"1.8.0.3.4"),PKG);
        reject(15,betaName,URL.replace(VERSION,"1.8.20261225.001c"),PKG);
        reject(15,"1.8.0b/../../evil",URL,PKG);
        checkResume();
        for (String invalid:new String[]{null, "", "a".repeat(63), "g".repeat(64)}) {
            cases++;
            try { UpdateInfo.validate(PKG,REPO,PKG,1,2,VERSION,URL,invalid); throw new AssertionError("Invalid checksum accepted"); }
            catch(java.io.IOException expected) {}
        }
        System.out.println("PASS: "+cases+" update version and trusted download cases for "+REPO);
    }
}
