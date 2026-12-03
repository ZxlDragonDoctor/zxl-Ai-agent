import java.io.*;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Java 17 standalone fixture. No Spring application, supplier endpoint or credentials. */
public final class HttpConnectionProbe {
    static final class Server implements AutoCloseable {
        final ServerSocket listener;
        final boolean resetOnReuse;
        final AtomicInteger accepted=new AtomicInteger(),posts=new AtomicInteger(),resets=new AtomicInteger();
        final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
        final ExecutorService handlers=Executors.newFixedThreadPool(4,r->{Thread t=new Thread(r,"probe-handler");t.setDaemon(true);return t;});
        final Thread acceptor;
        Server(boolean mode)throws IOException {
            resetOnReuse=mode;
            listener=new ServerSocket(0,8,InetAddress.getByName("127.0.0.1"));
            acceptor=new Thread(()->{
                while(!listener.isClosed())try {
                    Socket socket=listener.accept();sockets.add(socket);
                    if(accepted.incrementAndGet()>16){socket.close();continue;}
                    handlers.execute(()->serve(socket));
                }catch(IOException stopped){break;}
            },"probe-acceptor");
            acceptor.setDaemon(true);acceptor.start();
        }
        void serve(Socket socket) {
            try(socket) {
                socket.setSoTimeout(2500);
                var input=new BufferedReader(new InputStreamReader(socket.getInputStream(),java.nio.charset.StandardCharsets.US_ASCII));
                int sequence=0;
                while(true) {
                    String line=input.readLine();if(line==null)return;
                    if(!line.equals("POST /synthetic HTTP/1.1"))return;
                    int length=0,headers=0;
                    while((line=input.readLine())!=null&&!line.isEmpty()) {
                        if(++headers>32||line.length()>2048)return;
                        if(line.toLowerCase(java.util.Locale.ROOT).startsWith("content-length:"))length=Integer.parseInt(line.split(":",2)[1].strip());
                    }
                    if(line==null||length<1||length>64)return;
                    for(int i=0;i<length;i++)if(input.read()<0)return;
                    posts.incrementAndGet(); // Full POST observed before a deliberate response loss.
                    if(sequence++>0&&resetOnReuse){resets.incrementAndGet();socket.setSoLinger(true,0);return;}
                    socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: keep-alive\r\n\r\nOK".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                    socket.getOutputStream().flush();
                    if(!resetOnReuse){Thread.sleep(150);socket.setSoLinger(true,0);return;}
                }
            }catch(Exception controlledClose){/* Only fixed observation counters leave this fixture. */}
            finally{sockets.remove(socket);}
        }
        public void close()throws Exception {
            listener.close();acceptor.join(2000);
            for(Socket socket:sockets)try{socket.close();}catch(IOException ignored){}
            handlers.shutdownNow();
            if(acceptor.isAlive()||!handlers.awaitTermination(2,TimeUnit.SECONDS))throw new IllegalStateException("LOCAL_RESOURCE_SHUTDOWN_FAILED");
        }
    }
    record Result(boolean success,String causeTypes) {
        String json(){return "{\"success\":"+success+",\"causeTypes\":\""+causeTypes+"\"}";}
    }
    static HttpClient client(){return HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(2)).build();}
    static Result post(HttpClient client,URI endpoint) {
        try {
            var response=client.send(HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(3))
                .POST(HttpRequest.BodyPublishers.ofString("synthetic")).build(),HttpResponse.BodyHandlers.ofString());
            return new Result(response.statusCode()==200&&response.body().equals("OK"),"");
        }catch(Exception failure) {
            StringBuilder types=new StringBuilder();int depth=0;
            for(Throwable cause=failure;cause!=null&&depth++<8;cause=cause.getCause()) {
                if(types.length()>0)types.append('>');types.append(cause.getClass().getSimpleName());
            }
            return new Result(false,types.toString()); // No error message, URL, headers or body.
        }
    }
    public static void main(String[] args)throws Exception {
        if(args.length!=0)throw new IllegalArgumentException("NO_ENDPOINT_ARGUMENTS_ALLOWED");
        System.out.println("{\"jdkVersion\":\""+System.getProperty("java.version")+"\"}");
        for(boolean reset:new boolean[]{false,true})for(boolean fresh:new boolean[]{false,true})try(var server=new Server(reset)) {
            URI endpoint=URI.create("http://127.0.0.1:"+server.listener.getLocalPort()+"/synthetic");
            var shared=client();Result first=post(shared,endpoint);Thread.sleep(400);Result second=post(fresh?client():shared,endpoint);
            System.out.println("{\"mode\":\""+(reset?"FORCED_RESET_AFTER_REUSED_POST":"SERVER_CLOSES_IDLE_SOCKET")
                +"\",\"client\":\""+(fresh?"FRESH":"SHARED_DEFAULT")+"\",\"first\":"+first.json()+",\"second\":"+second.json()
                +",\"connections\":"+server.accepted.get()+",\"postsObserved\":"+server.posts.get()+",\"forcedResets\":"+server.resets.get()+"}");
        }
    }
}
