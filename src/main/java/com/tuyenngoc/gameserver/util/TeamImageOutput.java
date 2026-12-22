package com.tuyenngoc.gameserver.util;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;

public class TeamImageOutput {
    private final ArrayList<String> names;
    private final ArrayList<String> files;

    public TeamImageOutput() {
        this.names = new ArrayList<>();
        this.files = new ArrayList<>();
    }

    public final void addFile(String name, String file) {
        this.names.add(name);
        this.files.add(file);
    }

    public final byte[] output() {
        byte[] output;
        try {
            ByteArrayOutputStream bas = new ByteArrayOutputStream();
            DataOutputStream ds = new DataOutputStream(bas);
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            ds.writeByte(names.size());
            for (int i = 0; i < names.size(); i++) {
                String name = names.get(i);
                ds.writeByte(name.length());
                byte[] namePack = name.getBytes();
                GameDataEncryptor.encode(namePack);
                ds.write(namePack, 0, namePack.length);
                byte[] ab = Utils.getFile(files.get(i));
                if (ab == null) {
                    throw new IOException("File " + name + " not found!");
                }
                ds.writeShort(ab.length);
                data.write(ab, 0, ab.length);
            }
            byte[] dataPack = data.toByteArray();
            GameDataEncryptor.encode(dataPack);
            ds.write(dataPack, 0, dataPack.length);
            output = bas.toByteArray();
            data.close();
            bas.close();
            ds.close();
        } catch (IOException e) {
            output = null;
            e.printStackTrace();
        }
        return output;
    }
}
