package br.com.astralprime;

import android.content.Context;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class CatalogDisk {
    private static final long HOUR = 3600000L;
    private static final long LIMIT = 40L * 1024 * 1024;
    private static final ExecutorService refresh = Executors.newSingleThreadExecutor();

    interface Source<T> { T fetch(Api.BodyParser<T> parser) throws Api.ApiException; }

    private static File folder(Context c, String user) {
        return c!=null && user!=null && user.matches("[A-Za-z0-9._-]{3,80}")
                ? new File(c.getCacheDir(),"catalog-v1-"+user):null;
    }

    static <T> T read(Context c,String user,String name,Api.BodyParser<T> parser,Source<T> source) throws Api.ApiException {
        File dir=folder(c,user);
        if (dir==null) return source.fetch(parser);
        File file=new File(dir,name);
        long age=System.currentTimeMillis()-file.lastModified();
        if (file.isFile() && age>=0 && age<24*HOUR && file.length()<=LIMIT) {
            try (InputStream in=new AtomicFile(file).openRead()) {
                T result=parser.parse(in);
                if (age>=3*HOUR) refresh.execute(() -> {
                    if (!user.equals(Api.user())) return;
                    try { source.fetch(body -> write(dir,file,body,raw -> { drain(raw); return null; },user)); }
                    catch (Api.ApiException ignored) { }
                });
                return result;
            } catch (IOException | RuntimeException ignored) { new AtomicFile(file).delete(); }
        }
        return source.fetch(in -> write(dir,file,in,parser,user));
    }

    private static void drain(InputStream in) throws IOException {
        byte[] buffer=new byte[32768];
        while (in.read(buffer)>=0) { }
    }

    private static <T> T write(File dir,File file,InputStream in,Api.BodyParser<T> parser,String user) throws IOException {
        if ((!dir.isDirectory() && !dir.mkdirs()) || !user.equals(Api.user())) return parser.parse(in);
        AtomicFile atomic=new AtomicFile(file);
        FileOutputStream out;
        try { out=atomic.startWrite(); }
        catch (IOException ignored) { return parser.parse(in); }
        long[] bytes={0};
        boolean[] failure={false};
        InputStream tee=new InputStream() {
            @Override public int read() throws IOException {
                byte[] one=new byte[1];
                return read(one,0,1)<0?-1:one[0]&255;
            }
            @Override public int read(byte[] buffer,int offset,int length) throws IOException {
                int n=in.read(buffer,offset,length);
                if(n>0 && (bytes[0]+=n)<=LIMIT && !failure[0]) {
                    try { out.write(buffer,offset,n); }
                    catch (IOException error) { failure[0]=true; }
                }
                return n;
            }
        };
        boolean commit=false;
        try {
            T result=parser.parse(tee);
            drain(tee);
            commit=!failure[0] && bytes[0]<=LIMIT && user.equals(Api.user());
            return result;
        } finally {
            if(commit) atomic.finishWrite(out); else atomic.failWrite(out);
        }
    }

    static void clear(Context c,String user) {
        File dir=folder(c,user);
        File[] files=dir==null?null:dir.listFiles();
        if(files==null) return;
        for(File file:files) if(file.isFile()) file.delete();
        dir.delete();
    }
}
