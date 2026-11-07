package com.hc.bluetoothlibrary.bleBluetooth;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import com.hc.bluetoothlibrary.AllBluetoothManage;
import com.hc.bluetoothlibrary.DeviceModule;
import com.hc.bluetoothlibrary.IBluetoothStop;
import com.hc.bluetoothlibrary.tootl.IScanCallback;
import com.hc.bluetoothlibrary.tootl.IDataCallback;
import com.hc.bluetoothlibrary.tootl.ModuleParameters;
import com.hc.bluetoothlibrary.tootl.ToolClass;

import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import cn.hutool.core.util.ArrayUtil;


/*
 * 蓝牙的管理类
 * 这个类的实现，最好放在设计为单例模式
 * downloadBinder 通过这个成员变量控制服务
 *
 * 使用此类很简单:
 * 扫描模块  -->  void scanBlueTooth()
 * 连接模块  -->  void connectBluetooth(BluetoothDevice bluetoothDevice, Handler mDataHandler)
 * 发送数据  -->  void sendData(String data)
 * 断开模块  -->  void disConnectBluetooth()
 * */
public class BleBluetoothManage {

    static final int SERVICE_CALLBACK = 0x00;
    static final int SERVICE_CONNECT_SUCCEED = 0x01;
    static final int SERVICE_CONNECT_FAIL = 0x02;
    static final int SERVICE_ERROR_DISCONNECT = 0x03;
    static final int SERVICE_SEND_DATA_NUMBER = 0x04;
    static final int SERVICE_READ_LOG = 0x05;

    static final int SERVICE_READ_VELOCITY = 0x07;//实时速率

    static final int SERVICE_READ_MTU = 0x08;//设置MTU的回调

    static final String SERVICE_SEPARATOR = "/**separator**/";

    private BluetoothAdapter mBluetoothAdapter;// 蓝牙适配器

    private volatile ScanCallback mScanCallback;
    private ScanCallback mScanCallbackMessyCode;

    private BluetoothLeScanner mBluetoothLeScanner;//Android5.0以上的扫描方式

    private static final long SCAN_PERIOD = 20 * 1000;//扫描时间

    private final Handler mTimeHandler = new Handler();//延时执行
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    //扫描回调线程：Android 12+ 的 BluetoothDevice.getName 是同步 IPC，不能放在主线程
    private HandlerThread mScanThread;
    private Handler mScanThreadHandler;

    private final Map<String, String> mDeviceNameCache = new ConcurrentHashMap<>();

    private final Context mContext;

    private List<DeviceModule> mListDevices;//搜索得到的device

    private boolean isOffScan = true;//开关，搜索蓝牙的第一层开关


    //服务的控制类：1.setHandler() 设置handler 2.connect() 初步连接模块
    //             3.send() 发送数据          4.disconnect() 断开连接
    private BluetoothLeService.DownloadBinder downloadBinder;
    private final DeferredConnector<DeviceModule> deferredConnector = new DeferredConnector<>();
    private boolean isServiceBound;
    private boolean unbindScheduled;

    private IScanCallback mIScanCallback;//扫描回调
    private IDataCallback mIDataCallback;//连接数据回调

    private String mConnectedMac = null;//连接了的蓝牙模块物理地址

    private Handler mDataHandler;

    private final List<byte[]> mDataArray = new ArrayList<>();

    private final List<byte[]> mDataBuffArray = new ArrayList<>();//检测换行时，所保留上一次的缓存数据

    private int mModuleMtu = 20;


    //唯一指定构造方法
    public BleBluetoothManage(Context context) {
        this.mContext = context;

        init_ble();//初始化ble，打开蓝牙

        mScanThread = new HandlerThread("BleScan");
        mScanThread.start();
        mScanThreadHandler = new Handler(mScanThread.getLooper());

        initData();
        setHandler();
    }

    //初始化数据
    private void initData() {
        mListDevices = new ArrayList<>();
    }

    private void setHandler() {

        mDataHandler = new Handler(new Handler.Callback() {
            @Override
            public boolean handleMessage(@NonNull Message msg) {
                if (mIDataCallback == null) {
                    Log.e("AppRun" + getClass().getSimpleName(), "mIDataCallback is null");
                    return false;
                }
                switch (msg.what) {
                    case SERVICE_CALLBACK:
                        // 断开后残留的包不再拼接，否则会重新武装静默定时器
                        if (mConnectedMac != null) splicingData((byte[]) msg.obj);
                        break;
                    case SERVICE_CONNECT_SUCCEED:
                        if (getAddress() != null) mIDataCallback.connectionSucceed(getAddress());
                        break;
                    case SERVICE_CONNECT_FAIL:
                        if (getAddress() != null)
                            mIDataCallback.connectionFail(getAddress(), msg.obj.toString());
                        log("service connect fail " + getAddress());
                        //disConnectBluetooth();
                        break;
                    case SERVICE_ERROR_DISCONNECT:
                        if (getAddress() != null) mIDataCallback.errorDisconnect(getAddress());
                        break;
                    case SERVICE_SEND_DATA_NUMBER:
                        mIDataCallback.readNumber(Integer.parseInt(msg.obj.toString()));
                        break;
                    case SERVICE_READ_LOG:
                        String data = (String) msg.obj;
                        try {
                            mIDataCallback.readLog(ToolClass.analysis(data, 0, SERVICE_SEPARATOR),
                                    ToolClass.analysis(data, 1, SERVICE_SEPARATOR), ToolClass.analysis(data, 2, SERVICE_SEPARATOR));
                            //Log.e("AppRun" + getClass().getSimpleName(), "接收到，发送往AllBlue");
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                        break;
                    case SERVICE_READ_VELOCITY:
                        mIDataCallback.readVelocity((Integer) msg.obj);
                        break;
                    case SERVICE_READ_MTU:
                        mIDataCallback.callbackMTU((Integer) msg.obj);
                        break;
                }
                return false;
            }
        });

    }

    private String getAddress() {
        String address;
        try {
            address = downloadBinder.getDevice().getAddress();
        } catch (Exception e) {
            address = mConnectedMac;
            e.printStackTrace();
        }
        return address;
    }


    private final Runnable scanTimeout = () -> {
        stopScan();
        mIScanCallback.stopScan();
    };

    // 普通扫描每次创建独立回调，避免上一次的广播混入下一轮。
    public void scanBluetooth(IScanCallback iScanCallback) {
        if (!isOffScan) return;
        mIScanCallback = iScanCallback;
        if (mBluetoothAdapter == null) {
            mBluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
        }
        if (mBluetoothAdapter == null || !mBluetoothAdapter.isEnabled()) {
            throw new IllegalStateException("蓝牙不可用");
        }

        mListDevices.clear();
        isOffScan = false;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                mBluetoothLeScanner = mBluetoothAdapter.getBluetoothLeScanner();
                if (mBluetoothLeScanner == null) throw new IllegalStateException("蓝牙扫描不可用");
                mScanCallback = newScanCallback();
                ScanSettings settings = new ScanSettings.Builder()
                        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                        .build();
                mBluetoothLeScanner.startScan(null, settings, mScanCallback);
            } else if (!mBluetoothAdapter.startLeScan(mLeScanCallback)) {
                throw new IllegalStateException("启动蓝牙扫描失败");
            }
            mTimeHandler.postDelayed(scanTimeout, SCAN_PERIOD);
        } catch (RuntimeException failure) {
            isOffScan = true;
            mScanCallback = null;
            throw failure;
        }
    }

    public void stopScan() {
        if (isOffScan) return;
        isOffScan = true;
        mTimeHandler.removeCallbacks(scanTimeout);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            ScanCallback callback = mScanCallback;
            mScanCallback = null;
            if (callback != null) mBluetoothLeScanner.stopScan(callback);
        } else {
            mBluetoothAdapter.stopLeScan(mLeScanCallback);
        }
        log("搜索到个数: " + mListDevices.size());
    }

    //搜索蓝牙 --> 此方法用于蓝牙的名称转码，使其不会乱码
    public void scanBluetooth(List<DeviceModule> list, boolean isStart, final IScanCallback iScanCallback) {

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP || ((list == null || list.size() == 0) && isStart)) {
            log("不需要修正或是手机版本过低..");
            if (iScanCallback != null) iScanCallback.stopScan();
            return;
        }

        if (mBluetoothAdapter == null) {
            mBluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
        }
        if (mBluetoothLeScanner == null) {
            mBluetoothLeScanner = mBluetoothAdapter.getBluetoothLeScanner();
        }


        if (isStart) {
            setScanCallBackMessyCode(list);
            mTimeHandler.postDelayed(new Runnable() {
                @RequiresApi(api = Build.VERSION_CODES.LOLLIPOP)
                @Override
                public void run() {
                    log("自动停止扫描");
                    iScanCallback.stopScan();
                    mBluetoothLeScanner.stopScan(mScanCallbackMessyCode);
                }
            }, SCAN_PERIOD / 2);
        }

        if (isStart) {
            ScanSettings.Builder builder = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY);
            mBluetoothLeScanner.startScan(null, builder.build(), mScanCallbackMessyCode);
        } else {
            log("停止扫描");
            mTimeHandler.removeMessages(0);
            mBluetoothLeScanner.stopScan(mScanCallbackMessyCode);
            if (iScanCallback != null) iScanCallback.stopScan();
        }
    }

    //连接蓝牙
    public void connectBluetooth(final DeviceModule module, IDataCallback iDataCallback) {
        this.mIDataCallback = iDataCallback;
        mConnectedMac = module.getDevice().getAddress();
        log("获取需要连接的MAC: " + mConnectedMac);
        deferredConnector.submit(module);
        if (downloadBinder != null || isServiceBound) return;

        Intent serviceInter = new Intent(mContext, BluetoothLeService.class);
        isServiceBound = mContext.bindService(serviceInter, connection, Context.BIND_AUTO_CREATE);
        if (!isServiceBound) {
            deferredConnector.clear();
            log("绑定蓝牙服务失败");
            if (mIDataCallback != null) {
                mIDataCallback.connectionFail(mConnectedMac, "绑定蓝牙服务失败");
            }
        }
    }

    //断开蓝牙
    public void disConnectBluetooth() {
        // 收包静默定时器会回调已解绑的 binder，断开前必须清掉
        mCountDownHandler.removeMessages(0);
        // 残余字节不能带入下一次连接
        mDataArray.clear();
        mDataBuffArray.clear();
        mConnectedMac = null;
        deferredConnector.clear();
        // 断开期间的连接请求先挂起，等解绑完成后再重连，避免写进正在关闭的服务
        deferredConnector.detach();
        if (downloadBinder != null) downloadBinder.disconnect();
        if (!isServiceBound) {
            downloadBinder = null;
            return;
        }
        if (unbindScheduled) return;
        unbindScheduled = true;
        mTimeHandler.postDelayed(unbindRunnable, 500);
    }

    private final Runnable unbindRunnable = new Runnable() {
        @Override
        public void run() {
            unbindScheduled = false;
            try {
                if (isServiceBound) mContext.unbindService(connection);
            } catch (Exception e) {
                e.printStackTrace();
            }
            isServiceBound = false;
            deferredConnector.detach();
            downloadBinder = null;
            reconnectPending();
        }
    };

    //解绑窗口内收到的连接请求：按挂起的目标重新绑定服务
    private void reconnectPending() {
        String mac = mConnectedMac;
        if (mac == null || isServiceBound || !deferredConnector.hasPending()) return;
        Intent serviceInter = new Intent(mContext, BluetoothLeService.class);
        isServiceBound = mContext.bindService(serviceInter, connection, Context.BIND_AUTO_CREATE);
        if (!isServiceBound) {
            deferredConnector.clear();
            log("绑定蓝牙服务失败");
            if (mIDataCallback != null) mIDataCallback.connectionFail(mac, "绑定蓝牙服务失败");
        }
    }

    //获取当前连接的Mac
    public String getMac() {
        return mConnectedMac;
    }

    //绑定服务的回调
    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            final BluetoothLeService.DownloadBinder connectedBinder =
                    (BluetoothLeService.DownloadBinder) service;
            downloadBinder = connectedBinder;
            isServiceBound = true;
            connectedBinder.setHandler(mDataHandler);
            deferredConnector.attach(new DeferredConnector.Connection<DeviceModule>() {
                @Override
                public void connect(DeviceModule target) {
                    connectedBinder.connect(mContext, target);
                }
            });
            log("绑定服务..");
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            deferredConnector.detach();
            downloadBinder = null;
            log("onServiceDisconnected");
        }
    };

    /**
     * 设置MTU
     *
     * @param mtu:23 - 512
     */
    public void setMTU(int mtu) {
        if (downloadBinder != null) downloadBinder.setMTU(mtu);
    }

    //发送数据给模块
    public void sendData(byte[] data) {
        //downloadBinder.send(data);
        if (downloadBinder != null) downloadBinder.sendMultiple(data);
    }

    /**
     * 停止发送蓝牙
     *
     * @param iBluetoothStop:停止完成的回调
     */
    public void stopSend(IBluetoothStop iBluetoothStop) {
        if (downloadBinder != null) downloadBinder.stopSend(iBluetoothStop);
        Log.w("AppRun" + getClass().getSimpleName(), "停止发送");
    }

    /**
     * 设置文件的发送速度
     *
     * @param velocity:low,height,super,max
     */
    public void setSendFileVelocity(AllBluetoothManage.SendFileVelocity velocity, int speed) {
        if (downloadBinder != null) downloadBinder.setSendFileVelocity(velocity, speed);
        log("修改发送速率...");
    }


    private void splicingData(byte[] bytes) {
        mCountDownHandler.removeMessages(0);
        mDataArray.add(bytes);
        if (bytes.length > mModuleMtu) mModuleMtu = bytes.length;
        if (mDataArray.size() == 10) mIDataCallback.reading(true);
        if (mDataArray.size() >= ModuleParameters.getBleReadBuff() / mModuleMtu) {
            if (ModuleParameters.isCheckNewline()) checkNewlineData();
            dataToPhone();
        }
        mCountDownHandler.sendMessageDelayed(mCountDownHandler.obtainMessage(), ModuleParameters.getTime() * 3);
    }


    /**
     * 检查并处理换行
     * 当缓冲区buff满了之后，寻找到最后一个换行符，换行符后的数据保存在{@link #mDataBuffArray}里
     * 换行前的数据，正常输出，{@link #mDataBuffArray}里的数据，将添加到下一个缓冲区的头部
     */
    private synchronized void checkNewlineData() {
        byte newline = 10;//换行的ASCIIS码
        int bytePosition = -1;
        int dataPosition;

        for (dataPosition = mDataArray.size() - 1; dataPosition >= 0; dataPosition--) {
            bytePosition = ArrayUtil.lastIndexOf(mDataArray.get(dataPosition), newline);
            if (bytePosition != -1) break;
        }

        if (bytePosition == -1) return;
        if (dataPosition == mDataArray.size() - 1 && mDataArray.get(dataPosition).length - 1 == bytePosition)
            return;

        byte[] retainBytes = new byte[mDataArray.get(dataPosition).length - bytePosition - 1];//保留数组
        byte[] usableBytes = new byte[bytePosition + 1];//即用数据

        System.arraycopy(mDataArray.get(dataPosition), bytePosition + 1, retainBytes, 0, retainBytes.length);
        System.arraycopy(mDataArray.get(dataPosition), 0, usableBytes, 0, usableBytes.length);

        mDataBuffArray.add(retainBytes);
        if (dataPosition < mDataArray.size() - 1) {
            mDataBuffArray.addAll(mDataArray.subList(dataPosition + 1, mDataArray.size()));
            mDataArray.subList(dataPosition, mDataArray.size()).clear();
        } else mDataArray.remove(mDataArray.size() - 1);
        mDataArray.add(usableBytes);
    }

    private final Handler mCountDownHandler = new Handler(new Handler.Callback() {
        @Override
        public boolean handleMessage(@NonNull Message msg) {
            // 定时器可能晚于断开/解绑触发，此时回调与 binder 都不可用
            if (mIDataCallback == null) return false;
            dataToPhone();
            if (downloadBinder != null) downloadBinder.receiveComplete();//通知服务那边，数据已经接收完毕
            mIDataCallback.reading(false);
            return false;
        }
    });

    private void dataToPhone() {
        int length = 0;

        for (byte[] bytes : mDataArray) {
            length += bytes.length;
        }

        byte[] bytes = new byte[length];
        int start = 0;
        for (byte[] data : mDataArray) {
            System.arraycopy(data, 0, bytes, start, data.length);
            start += data.length;
        }
        mIDataCallback.readData(bytes.clone(), mConnectedMac);
        mDataArray.clear();
        if (!mDataBuffArray.isEmpty()) {
            mDataArray.addAll(mDataBuffArray);
            mDataBuffArray.clear();
        }
    }

    // 扫描蓝牙回调 device和rssi的回调
    private final BluetoothAdapter.LeScanCallback mLeScanCallback =
            new BluetoothAdapter.LeScanCallback() {
                @Override
                public void onLeScan(final BluetoothDevice device, final int rssi,
                                     byte[] scanRecord) {
                    mMainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            //mLeDeviceListAdapter.addDevice(device);
                            //log(device.toString());
                            if (!isOffScan) addDeviceModel(device, rssi, null, null);
                        }
                    });
                }
            };

    //Android5.0以上扫描蓝牙回调，支持名称中文
    @RequiresApi(api = Build.VERSION_CODES.LOLLIPOP)
    private ScanCallback newScanCallback() {
        return new ScanCallback() {
            @Override
            public void onScanResult(int callbackType, final ScanResult result) {
                mScanThreadHandler.post(() -> {
                    if (mScanCallback != this) return;
                    try {
                        handleScanResult(result, this);
                    } catch (SecurityException failure) {
                        onScanFailed(ScanCallback.SCAN_FAILED_INTERNAL_ERROR);
                    }
                });
            }

            @Override
            public void onScanFailed(final int errorCode) {
                mMainHandler.post(() -> {
                    if (mScanCallback != this) return;
                    try {
                        stopScan();
                    } catch (RuntimeException failure) {
                        log("停止失败的蓝牙扫描: " + failure.getMessage());
                    }
                    mIScanCallback.scanFailed(errorCode);
                });
            }
        };
    }

    // 扫描线程上执行：名称解析与广播解析不占用主线程
    @RequiresApi(api = Build.VERSION_CODES.LOLLIPOP)
    private void handleScanResult(final ScanResult result, ScanCallback callback) {
        final BluetoothDevice device = result.getDevice();

        // 每条广播只取一次名称并缓存，getName 在 Android 12+ 是同步 IPC
        final String systemName = device == null ? null : getCachedDeviceName(device);
        String moduleName = null;
        if (null != device && null != result.getScanRecord() && ToolClass.pattern(systemName)) {
            try {
                byte[] name = ParseLeAdvData.adv_report_parse(ParseLeAdvData.BLE_GAP_AD_TYPE_COMPLETE_LOCAL_NAME, result.getScanRecord().getBytes());
                if (name != null) {
                    moduleName = new String(name, "GBK");
                }
            } catch (UnsupportedEncodingException e) {
                e.printStackTrace();
            }
        }
        if (moduleName == null && device != null)
            moduleName = systemName;

        final String finalModuleName = moduleName;
        mMainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (mScanCallback == callback) addDeviceModel(device, result.getRssi(), finalModuleName, result);
            }
        });
    }

    private String getCachedDeviceName(BluetoothDevice device) {
        String address = device.getAddress();
        String name = mDeviceNameCache.get(address);
        if (name != null) return name;
        name = device.getName();
        if (name != null) mDeviceNameCache.put(address, name);
        return name;
    }

    @RequiresApi(api = Build.VERSION_CODES.LOLLIPOP)
    private void setScanCallBackMessyCode(final List<DeviceModule> list) {
        mScanCallbackMessyCode = new ScanCallback() {
            @Override
            public void onScanResult(int callbackType, final ScanResult result) {
                final BluetoothDevice device = result.getDevice();
                if (device.getAddress().equals("F4:85:50:94:DD:DC")) {
                    Log.e("AppRun", "找到42模块");
                }
                boolean isEquals = false;
                int listNumber = 0;
                for (; listNumber < list.size(); listNumber++) {
                    if (device != null && list.get(listNumber).getMac().equals(device.getAddress())) {
                        if (ToolClass.pattern(list.get(listNumber).getName())) {
                            isEquals = true;
                            break;
                        }
                    }
                }
                if (!isEquals) {
                    return;
                }
                String moduleName = null;
                if (null != result.getScanRecord() && ToolClass.pattern(device.getName())) {
                    try {
                        byte[] name = ParseLeAdvData.adv_report_parse(ParseLeAdvData.BLE_GAP_AD_TYPE_COMPLETE_LOCAL_NAME, result.getScanRecord().getBytes());
                        if (name != null) {
                            moduleName = new String(name, "GBK");
                        }
                    } catch (UnsupportedEncodingException e) {
                        e.printStackTrace();
                    }
                }
                if (moduleName == null)
                    moduleName = device.getName();
                list.remove(listNumber);
                list.add(listNumber, new DeviceModule(device, result.getRssi(), moduleName, mContext, result));
            }

            @Override
            public void onScanFailed(final int errorCode) {
                super.onScanFailed(errorCode);
                mMainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(mContext, "扫描出错:" + errorCode, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        };
    }


    //添加搜索到的模块 --> 已经去除重复
    private void addDeviceModel(BluetoothDevice device, int rssi, String name, ScanResult result) {
        if (mListDevices.size() == 0) {
            mListDevices.add(new DeviceModule(device, rssi, name, mContext, result));
            mIScanCallback.updateRecycler(mListDevices.get(0));
            return;
        }

        for (DeviceModule mListDevice : mListDevices) {
            if (mListDevice.getDevice().toString().equals(device.toString())) {
                mListDevice.setRssi(rssi);
                mListDevice.updateIBeacon(device);
                mIScanCallback.updateExistingDevice(mListDevice);
                return;
            }
        }
        DeviceModule deviceModule = new DeviceModule(device, rssi, name, mContext, result);
        mListDevices.add(deviceModule);
        mIScanCallback.updateRecycler(deviceModule);
    }

    //初始化ble
    private void init_ble() {
        // 手机硬件支持蓝牙
        if (!mContext.getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_BLUETOOTH_LE)) {
            Toast.makeText(mContext, "不支持BLE蓝牙，请退出...", Toast.LENGTH_SHORT).show();
            ((Activity) mContext).finish();
            return;
        }
        // Initializes Bluetooth adapter.
        // 获取手机本地的蓝牙适配器
        final BluetoothManager bluetoothManager = (BluetoothManager) mContext.getSystemService(Context.BLUETOOTH_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            mBluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
            mBluetoothLeScanner = mBluetoothAdapter.getBluetoothLeScanner();
        } else {
            mBluetoothAdapter = bluetoothManager.getAdapter();
        }
    }

    private void log(String str) {
        Log.d("AppRun" + getClass().getSimpleName(), str);
        if (mIDataCallback != null) {
            mIDataCallback.readLog(getClass().getSimpleName(), str, "d");
        }
    }
}
