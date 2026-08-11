package com.mtg.voucher;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class RouterOsApi implements Closeable {
    private final Socket socket;
    private final InputStream in;
    private final OutputStream out;

    public RouterOsApi(String host, int port, String username, String password) throws Exception {
        socket = new Socket();
        socket.connect(new java.net.InetSocketAddress(host, port), 8000);
        socket.setSoTimeout(12000);
        in = socket.getInputStream();
        out = socket.getOutputStream();

        List<Map<String,String>> reply = command(Arrays.asList(
                "/login",
                "=name=" + username,
                "=password=" + password
        ));
        if (!lastDone && lastTrap != null) throw new IOException(lastTrap);
    }

    private boolean lastDone = false;
    private String lastTrap = null;

    public List<Map<String,String>> command(String... words) throws Exception {
        return command(Arrays.asList(words));
    }

    public List<Map<String,String>> command(List<String> words) throws Exception {
        lastDone = false;
        lastTrap = null;
        for (String w : words) writeWord(w);
        writeWord("");
        out.flush();

        List<Map<String,String>> rows = new ArrayList<>();
        Map<String,String> current = new LinkedHashMap<>();

        while (true) {
            String word = readWord();
            if (word == null) throw new EOFException("Router closed API connection");
            if (word.isEmpty()) {
                if (!current.isEmpty()) {
                    String type = current.get("!type");
                    if ("!re".equals(type)) rows.add(new LinkedHashMap<>(current));
                    if ("!trap".equals(type) || "!fatal".equals(type)) {
                        lastTrap = current.getOrDefault("message", "RouterOS API error");
                    }
                    if ("!done".equals(type)) {
                        lastDone = true;
                        if (lastTrap != null) throw new IOException(lastTrap);
                        return rows;
                    }
                    current.clear();
                }
                continue;
            }
            if (word.startsWith("!")) {
                current.put("!type", word);
            } else if (word.startsWith("=")) {
                int second = word.indexOf('=', 1);
                if (second > 0) current.put(word.substring(1, second), word.substring(second + 1));
            }
        }
    }

    private void writeWord(String word) throws IOException {
        byte[] data = word.getBytes(StandardCharsets.UTF_8);
        writeLength(data.length);
        out.write(data);
    }

    private String readWord() throws IOException {
        int len = readLength();
        if (len < 0) return null;
        if (len == 0) return "";
        byte[] data = new byte[len];
        int off = 0;
        while (off < len) {
            int r = in.read(data, off, len - off);
            if (r < 0) throw new EOFException();
            off += r;
        }
        return new String(data, StandardCharsets.UTF_8);
    }

    private void writeLength(int len) throws IOException {
        if (len < 0x80) {
            out.write(len);
        } else if (len < 0x4000) {
            len |= 0x8000;
            out.write((len >> 8) & 0xFF);
            out.write(len & 0xFF);
        } else if (len < 0x200000) {
            len |= 0xC00000;
            out.write((len >> 16) & 0xFF);
            out.write((len >> 8) & 0xFF);
            out.write(len & 0xFF);
        } else if (len < 0x10000000) {
            len |= 0xE0000000;
            out.write((len >> 24) & 0xFF);
            out.write((len >> 16) & 0xFF);
            out.write((len >> 8) & 0xFF);
            out.write(len & 0xFF);
        } else {
            out.write(0xF0);
            out.write((len >> 24) & 0xFF);
            out.write((len >> 16) & 0xFF);
            out.write((len >> 8) & 0xFF);
            out.write(len & 0xFF);
        }
    }

    private int readLength() throws IOException {
        int c = in.read();
        if (c < 0) return -1;
        if ((c & 0x80) == 0) return c;
        if ((c & 0xC0) == 0x80) {
            int c2 = in.read();
            return ((c & ~0xC0) << 8) | c2;
        }
        if ((c & 0xE0) == 0xC0) {
            int c2 = in.read(), c3 = in.read();
            return ((c & ~0xE0) << 16) | (c2 << 8) | c3;
        }
        if ((c & 0xF0) == 0xE0) {
            int c2 = in.read(), c3 = in.read(), c4 = in.read();
            return ((c & ~0xF0) << 24) | (c2 << 16) | (c3 << 8) | c4;
        }
        if ((c & 0xF8) == 0xF0) {
            int b1 = in.read(), b2 = in.read(), b3 = in.read(), b4 = in.read();
            return (b1 << 24) | (b2 << 16) | (b3 << 8) | b4;
        }
        throw new IOException("Invalid API length");
    }

    @Override public void close() throws IOException { socket.close(); }
}
