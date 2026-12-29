// btctl: Bluetooth control for the 77's Chromecast, run from the adb shell (todo 3j6k, 2026-12-02).
//
//   adb shell CLASSPATH=/data/local/tmp/btctl.dex app_process / BtCtl list
//   ... BtCtl connect AA:BB:CC:DD:EE:FF      (asks the stack to connect every enabled profile)
//   ... BtCtl disconnect AA:BB:CC:DD:EE:FF
//   ... BtCtl wake AA:BB:CC:DD:EE:FF [secs]   (SDP-page first; connect only if the pair answers: no toast)
//   ... BtCtl probe AA:BB:CC:DD:EE:FF         (SDP-page only, prints on/off)
//
// Why app_process: BluetoothDevice.connect() is a @SystemApi needing BLUETOOTH_PRIVILEGED. No app we can
// install gets that, but the shell uid (2000) holds it, and code started with app_process runs as shell.
// `cmd bluetooth_manager` on Android 14 only has enable/disable.
//
// list prints one line per bonded device: MAC<TAB>connected(0/1)<TAB>major class hex<TAB>name
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.AttributionSource;
import android.os.Looper;
import java.lang.reflect.Method;

public class BtCtl {
    static BluetoothAdapter adapter() throws Exception {
        AttributionSource src = new AttributionSource.Builder(2000).setPackageName("com.android.shell").build();
        Method m = BluetoothAdapter.class.getDeclaredMethod("createAdapter", AttributionSource.class);
        m.setAccessible(true);
        return (BluetoothAdapter) m.invoke(null, src);
    }

    static Object call(Object o, String name) throws Exception {
        Method m = o.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        return m.invoke(o);
    }

    public static void main(String[] args) throws Exception {
        Looper.prepareMainLooper();
        // app_process skips ActivityThread, so the Bluetooth mainline module has no service manager yet
        // ("BluetoothServiceManager is null"). This is what an app process runs at startup.
        Method init = Class.forName("android.app.ActivityThread").getDeclaredMethod("initializeMainlineModules");
        init.setAccessible(true);
        init.invoke(null);
        if (args.length == 0) { System.err.println("usage: BtCtl list | connect MAC | disconnect MAC"); System.exit(2); }
        BluetoothAdapter ad = adapter();
        switch (args[0]) {
            case "list":
                for (BluetoothDevice d : ad.getBondedDevices()) {
                    boolean c = (Boolean) call(d, "isConnected");
                    int major = d.getBluetoothClass() == null ? 0 : d.getBluetoothClass().getMajorDeviceClass();
                    System.out.println(d.getAddress() + "\t" + (c ? 1 : 0) + "\t" + Integer.toHexString(major) + "\t" + d.getName());
                }
                break;
            case "wake": {
                // Quiet version of connect (todo th43): a plain connect to a pair that is switched off fails
                // after paging, and every failure makes the Chromecast toast "<name> disconnected". So first
                // ask for an SDP record lookup, which pages the pair without touching any audio profile (no
                // toast). Only if a link comes up (the pair is on and in range) do we ask for the real connect.
                if (args.length < 2) { System.err.println("need a MAC"); System.exit(2); }
                BluetoothDevice w = ad.getRemoteDevice(args[1].toUpperCase());
                long waitMs = args.length > 2 ? Long.parseLong(args[2]) * 1000 : 8000;
                boolean on = (Boolean) call(w, "isConnected");
                if (!on) {
                    w.fetchUuidsWithSdp();
                    for (long t = 0; t < waitMs && !on; t += 200) {
                        Thread.sleep(200);
                        on = (Boolean) call(w, "isConnected");
                    }
                }
                if (!on) { System.out.println("wake " + w.getAddress() + " -> off"); System.exit(3); }
                Object wr = call(w, "connect");
                System.out.println("wake " + w.getAddress() + " -> on, connect " + wr);
                System.exit(Integer.valueOf(0).equals(wr) ? 0 : 1);
                break;
            }
            case "probe": {
                // SDP-only reachability check, no connect (for testing the quiet path).
                BluetoothDevice p = ad.getRemoteDevice(args[1].toUpperCase());
                boolean on = (Boolean) call(p, "isConnected");
                if (!on) {
                    p.fetchUuidsWithSdp();
                    for (long t = 0; t < 8000 && !on; t += 200) { Thread.sleep(200); on = (Boolean) call(p, "isConnected"); }
                }
                System.out.println("probe " + p.getAddress() + " -> " + (on ? "on" : "off"));
                break;
            }
            case "connect":
            case "disconnect":
                if (args.length < 2) { System.err.println("need a MAC"); System.exit(2); }
                BluetoothDevice d = ad.getRemoteDevice(args[1].toUpperCase());
                Object r = call(d, args[0]);
                System.out.println(args[0] + " " + d.getAddress() + " -> " + r);  // 0 = BluetoothStatusCodes.SUCCESS
                System.exit(Integer.valueOf(0).equals(r) ? 0 : 1);
                break;
            default:
                System.err.println("unknown command " + args[0]); System.exit(2);
        }
    }
}
