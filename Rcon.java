package dev.mcagent.agent;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** РљР»РёРµРЅС‚ RCON (РїСЂРѕС‚РѕРєРѕР» Source RCON, РєР°Рє РІ Minecraft). */
final class Rcon implements Closeable {
    private static final int TYPE_RESPONSE = 0;
    private static final int TYPE_COMMAND = 2; // РґР»СЏ РѕС‚РІРµС‚Р° РЅР° Р°РІС‚РѕСЂРёР·Р°С†РёСЋ С‚РѕР¶Рµ 2
    private static final int TYPE_AUTH = 3;

    private final String host;
    private final int port;
    private final String password;
    private Socket socket;
    private DataInputStream in;
    private OutputStream out;
    private int nextId = 1;

    Rcon(String host, int port, String password) {
        this.host = host;
        this.port = port;
        this.password = password;
    }

    /** Р’С‹РїРѕР»РЅСЏРµС‚ РєРѕРјР°РЅРґСѓ (Р±РµР· СЃР»СЌС€Р°) Рё РІРѕР·РІСЂР°С‰Р°РµС‚ РѕС‚РІРµС‚ СЃРµСЂРІРµСЂР°. */
    synchronized String command(String cmd) throws IOException {
        if (socket == null || socket.isClosed()) {
            connect();
        }
        try {
            int id = send(TYPE_COMMAND, cmd);
            while (true) {
                Packet p = read();
                if (p.id == id) return p.body;
                // РёРЅР°С‡Рµ СЌС‚Рѕ С…РІРѕСЃС‚ РѕС‚ РїСЂРµРґС‹РґСѓС‰РµРіРѕ РґР»РёРЅРЅРѕРіРѕ РѕС‚РІРµС‚Р°, РїСЂРѕРїСѓСЃРєР°РµРј
            }
        } catch (IOException e) {
            close(); // СЃР»РµРґСѓСЋС‰РёР№ РІС‹Р·РѕРІ РїРµСЂРµРїРѕРґРєР»СЋС‡РёС‚СЃСЏ; РєРѕРјР°РЅРґСѓ РїРѕРІС‚РѕСЂРЅРѕ РЅРµ С€Р»С‘Рј, С‡С‚РѕР±С‹ РЅРµ РІС‹РїРѕР»РЅРёС‚СЊ РґРІР°Р¶РґС‹
            throw e;
        }
    }

    private void connect() throws IOException {
        close();
        Socket s = new Socket();
        s.connect(new InetSocketAddress(host, port), 5000);
        s.setSoTimeout(10_000);
        s.setTcpNoDelay(true);
        socket = s;
        in = new DataInputStream(s.getInputStream());
        out = s.getOutputStream();
        try {
            int id = send(TYPE_AUTH, password);
            while (true) {
                Packet p = read();
                if (p.type == TYPE_COMMAND) { // РѕС‚РІРµС‚ РЅР° Р°РІС‚РѕСЂРёР·Р°С†РёСЋ
                    if (p.id == -1 || p.id != id) throw new IOException("RCON: РЅРµРІРµСЂРЅС‹Р№ РїР°СЂРѕР»СЊ");
                    return;
                }
            }
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    private int send(int type, String body) throws IOException {
        int id = nextId++;
        if (nextId > 1_000_000) nextId = 1;
        byte[] payload = body.getBytes(StandardCharsets.UTF_8);
        ByteBuffer b = ByteBuffer.allocate(4 + 4 + 4 + payload.length + 2).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(4 + 4 + payload.length + 2); // РґР»РёРЅР° Р±РµР· СЌС‚РѕРіРѕ РїРѕР»СЏ
        b.putInt(id);
        b.putInt(type);
        b.put(payload);
        b.put((byte) 0).put((byte) 0);
        out.write(b.array());
        out.flush();
        return id;
    }

    private static final class Packet {
        int id;
        int type;
        String body;
    }

    private Packet read() throws IOException {
        int len = Integer.reverseBytes(in.readInt());
        if (len < 10 || len > 1_000_000) throw new IOException("RCON: СЃС‚СЂР°РЅРЅС‹Р№ СЂР°Р·РјРµСЂ РїР°РєРµС‚Р° " + len);
        Packet p = new Packet();
        p.id = Integer.reverseBytes(in.readInt());
        p.type = Integer.reverseBytes(in.readInt());
        byte[] body = new byte[len - 10];
        in.readFully(body);
        in.readFully(new byte[2]);
        p.body = new String(body, StandardCharsets.UTF_8);
        return p;
    }

    @Override
    public synchronized void close() {
        if (socket != null) {
            try { socket.close(); } catch (IOException ignored) { }
        }
        socket = null;
        in = null;
        out = null;
    }
}
