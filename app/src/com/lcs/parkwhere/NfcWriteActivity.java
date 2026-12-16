package com.lcs.parkwhere;

import android.app.Activity;
import android.net.Uri;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.Ndef;
import android.nfc.tech.NdefFormatable;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 把 NFC 贴纸写成「泊位」的触发标签。
 *
 * 写入的是一条 NDEF URI 记录：parkwhere://park。之后把贴纸贴在车把或支架上，
 * 手机碰一下，系统会按 AndroidManifest 里的 NDEF_DISCOVERED 过滤器把泊位叫起来，
 * MainActivity 收到后直接记住当前车位。
 */
public class NfcWriteActivity extends Activity {

    public static final String TARGET_URI = "parkwhere://park";

    private NfcAdapter nfc;
    private TextView state;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeUtil.apply(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_nfc_write);
        state = (TextView) findViewById(R.id.tv_nfc_state);
        nfc = NfcAdapter.getDefaultAdapter(this);
        if (nfc == null) {
            state.setText("这台设备不支持 NFC");
        } else if (!nfc.isEnabled()) {
            state.setText("NFC 未开启，请在系统设置里打开");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (nfc == null) {
            return;
        }
        nfc.enableReaderMode(this, new NfcAdapter.ReaderCallback() {
            @Override
            public void onTagDiscovered(final Tag tag) {
                writeTag(tag);
            }
        }, NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_NFC_B
                | NfcAdapter.FLAG_READER_NFC_F | NfcAdapter.FLAG_READER_NFC_V
                | NfcAdapter.FLAG_READER_NFC_BARCODE
                | NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (nfc != null) {
            nfc.disableReaderMode(this);
        }
    }

    private void writeTag(Tag tag) {
        NdefMessage msg = new NdefMessage(new NdefRecord[]{
                NdefRecord.createUri(Uri.parse(TARGET_URI))});
        try {
            Ndef ndef = Ndef.get(tag);
            if (ndef != null) {
                ndef.connect();
                if (!ndef.isWritable()) {
                    post("这个标签是只读的");
                    ndef.close();
                    return;
                }
                ndef.writeNdefMessage(msg);
                ndef.close();
                post("写入成功 · 以后碰一下就会记住车位");
                return;
            }
            NdefFormatable f = NdefFormatable.get(tag);
            if (f != null) {
                f.connect();
                f.format(msg);
                f.close();
                post("写入成功 · 以后碰一下就会记住车位");
                return;
            }
            post("这个标签不支持 NDEF 写入");
        } catch (Exception e) {
            post("写入失败：" + e.getMessage());
        }
    }

    private void post(final String s) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (state != null) {
                    state.setText(s);
                }
                Toast.makeText(NfcWriteActivity.this, s, Toast.LENGTH_LONG).show();
            }
        });
    }
}
