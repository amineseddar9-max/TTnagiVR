package com.ttnagi.vrlink;

import android.bluetooth.*;
import android.content.Intent;
import android.os.Build;
import com.getcapacitor.*;
import com.getcapacitor.annotation.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

@CapacitorPlugin(name = "Link", permissions = {@Permission(alias = "bt", strings = {"android.permission.BLUETOOTH_CONNECT", "android.permission.BLUETOOTH_ADVERTISE"})})
public class LinkPlugin extends Plugin {
  private DatagramSocket sock; private volatile InetAddress peer; private volatile int peerPort;
  private final ExecutorService ex = Executors.newSingleThreadExecutor();
  private BluetoothHidDevice hid; private BluetoothDevice host;
  // HID gamepad: id 1, 16 buttons, 4 axes (X,Y,Z,Rz) signed 8-bit
  private static final String DESC = "05010905A1018501" + "050919012910" + "1500250175019510" + "8102" + "0501" + "0930093109320935" + "1581257F75089504" + "8102C0";

  private static byte[] hex(String s) { byte[] b = new byte[s.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16); return b; }

  private void open(int port) throws Exception {
    if (sock != null) sock.close();
    sock = new DatagramSocket(null); sock.setReuseAddress(true); sock.bind(new InetSocketAddress(port));
    final DatagramSocket s = sock;
    new Thread(() -> {
      byte[] buf = new byte[256];
      while (!s.isClosed()) {
        try {
          DatagramPacket p = new DatagramPacket(buf, buf.length); s.receive(p);
          peer = p.getAddress(); peerPort = p.getPort();
          JSObject o = new JSObject(); o.put("d", new String(p.getData(), 0, p.getLength())); notifyListeners("msg", o);
        } catch (Exception e) {}
      }
    }).start();
  }

  @PluginMethod public void ip(PluginCall c) {
    String r = "";
    try {
      for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
        for (InetAddress a : Collections.list(n.getInetAddresses()))
          if (a instanceof Inet4Address && !a.isLoopbackAddress() && (r.isEmpty() || n.getName().contains("wlan") || n.getName().startsWith("ap"))) r = a.getHostAddress();
    } catch (Exception e) {}
    JSObject o = new JSObject(); o.put("ip", r); c.resolve(o);
  }

  @PluginMethod public void listen(PluginCall c) {
    try { open(c.getInt("port", 7777)); c.resolve(); } catch (Exception e) { c.reject(e.toString()); }
  }

  @PluginMethod public void send(PluginCall c) {
    final String ip = c.getString("ip", ""), d = c.getString("d", ""); final int pt = c.getInt("port", 7777);
    ex.execute(() -> {
      try {
        if (sock == null || sock.isClosed()) open(0);
        byte[] b = d.getBytes(); InetAddress a = ip.isEmpty() ? peer : InetAddress.getByName(ip); int q = ip.isEmpty() ? peerPort : pt;
        if (a != null) sock.send(new DatagramPacket(b, b.length, a, q));
      } catch (Exception e) {}
    });
    c.resolve();
  }

  @PluginMethod public void hidStart(PluginCall c) {
    if (Build.VERSION.SDK_INT < 28) { c.reject("Android 9+ needed"); return; }
    if (Build.VERSION.SDK_INT >= 31 && getPermissionState("bt") != PermissionState.GRANTED) { requestPermissionForAlias("bt", c, "hidPerm"); return; }
    hidGo(c);
  }

  @PermissionCallback private void hidPerm(PluginCall c) {
    if (getPermissionState("bt") == PermissionState.GRANTED) hidGo(c); else c.reject("permission");
  }

  private void hidGo(PluginCall c) {
    BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
    if (a == null || !a.isEnabled()) { c.reject("Bluetooth off"); return; }
    boolean ok = a.getProfileProxy(getContext(), new BluetoothProfile.ServiceListener() {
      public void onServiceConnected(int p, BluetoothProfile pr) {
        hid = (BluetoothHidDevice) pr;
        boolean r = hid.registerApp(new BluetoothHidDeviceAppSdpSettings("TTnagi Pad", "VR gamepad", "TTnagi", BluetoothHidDevice.SUBCLASS1_COMBO, hex(DESC)), null, null, ex, new BluetoothHidDevice.Callback() {
          @Override public void onConnectionStateChanged(BluetoothDevice d, int s) {
            host = s == BluetoothProfile.STATE_CONNECTED ? d : null;
            JSObject o = new JSObject(); o.put("s", s); notifyListeners("hid", o);
          }
        });
        if (!r) { c.reject("HID unsupported"); return; }
        Intent i = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
        i.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300);
        getActivity().startActivity(i);
        c.resolve();
      }
      public void onServiceDisconnected(int p) { hid = null; }
    }, BluetoothProfile.HID_DEVICE);
    if (!ok) c.reject("HID unsupported");
  }

  @PluginMethod public void hidSend(PluginCall c) {
    if (hid != null && host != null) {
      int b = c.getInt("b", 0);
      byte[] r = {(byte) b, (byte) (b >> 8), (byte) (int) c.getInt("x", 0), (byte) (int) c.getInt("y", 0), 0, 0};
      hid.sendReport(host, 1, r);
    }
    c.resolve();
  }
    }
