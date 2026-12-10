package org.wrenchmask.app;

import android.Manifest;
import android.app.*;
import android.os.*;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.wrenchmask.app.Protocol.Write;

public class MainActivity extends Activity {
    final Handler main=new Handler(Looper.getMainLooper());
    final int BG=Color.rgb(16,21,28), PANEL=Color.rgb(26,35,46), INK=Color.rgb(234,242,246), ACCENT=Color.rgb(57,228,212);
    BluetoothAdapter adapter; BluetoothGatt gatt; BluetoothGattCharacteristic command,draw;
    BluetoothLeScanner scanner; boolean scanning,ready,inFlight,resyncNeeded=true; int generation; String deviceName="Очки";
    TextView status,details; LinearLayout root,deviceList; AlertDialog scanDialog; PixelView preview,editor;
    final Set<String> found=new HashSet<>(); final ArrayList<Button> emotionButtons=new ArrayList<>();
    final ArrayDeque<Write> queue=new ArrayDeque<>();
    boolean[] current=new boolean[432], requested=new boolean[432], target; String requestedName="Крестики",sendingName=""; int sent,total; boolean fastMode=false,frameFast,frameReset;long frameStarted;
    final String[] names={"Обычные","Радость","Злость","Удивление","Грусть","Крестики","Подмигнуть","Круглые","Спирали @ @","Решётки # #","Ухмылка ~ ^","Звёздочки * *","Равно = =","Девятки 9 9","Точки · ·","Зажмуриться > <","Вопросы ? ?","Сон Z Z","Точки с запятой","Восклицание ! !","Любовь <3 <3"};
    Write activePacket;
    private EmgClient emg;
    private RemoteClient remote;
    private TextView remoteStatus;
    private boolean remoteConnected;
    private final int[] remoteActions = {3, 2, 16, 21, 10, 4};
    private TextView emgStatus;
    private Switch smileControl;
    private boolean emgApplying;
    private int lastAutoFace = -1;
    private boolean sessionActive, reconnectGlasses;
    private BluetoothDevice lastGlasses;
    private String lastGlassesName;
    private final Runnable reconnect = () -> {
        if (reconnectGlasses && sessionActive && gatt == null && lastGlasses != null) {
            preserveMemoryConnection = false;
            open(lastGlasses, lastGlassesName);
        }
    };
    private int motionIntervalMs = 5_000;
    private int motionDistance = 1, motionPhase;
    private static final int MOTION_HOLD_MS = 120;
    private boolean motionEnabledV1, foreground, motionActive, memoryProbe, preserveMemoryConnection;

    private final Runnable startMotion = () -> {
        if (!canMove() || target != null || inFlight || !queue.isEmpty()) return;
        boolean[] moved = Motion.shift(requested, motionDistance, motionPhase++);
        if (Arrays.equals(moved, requested)) {
            scheduleMotion();
            return;
        }
        motionActive = true;
        beginFrame(moved, "Мерцание контура", true);
    };

    private final Runnable endMotion = this::cancelMotion;

    private boolean canMove() {
        if (sessionActive || memoryProbe || !motionEnabledV1 || !foreground || !ready) return false;
        for (boolean pixel : requested) if (pixel) return true;
        return false;
    }

    private void scheduleMotion() {
        updateMotionScreen();
        main.removeCallbacks(startMotion);
        if (canMove() && !motionActive && target == null && !inFlight && queue.isEmpty()) {
            main.postDelayed(startMotion, motionIntervalMs);
        }
    }

    private void cancelMotion() {
        updateMotionScreen();
        main.removeCallbacks(startMotion);
        main.removeCallbacks(endMotion);
        if (!motionActive) return;
        motionActive = false;
        if (ready && target == null && !inFlight && queue.isEmpty()) {
            beginFrame(requested, requestedName, true);
        }
    }

    private void updateMotionScreen() {
        if (root != null) root.setKeepScreenOn(foreground && ready && (remoteConnected || motionEnabledV1 || (smileControl != null && smileControl.isChecked())));
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        scheduleMotion();
    }

    @Override protected void onPause() {
        foreground = false;
        lastAutoFace = -1;
        cancelMotion();
        super.onPause();
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state); getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        BluetoothManager manager=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);adapter=manager==null?null:manager.getAdapter();
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(BG);root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(20),dp(14),dp(20),dp(24));scroll.addView(root);setContentView(scroll);
        root.setOnApplyWindowInsetsListener((v,i)->{if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=i.getInsets(WindowInsets.Type.systemBars());v.setPadding(dp(20)+bars.left,dp(14)+bars.top,dp(20)+bars.right,dp(24)+bars.bottom);}return i;});
        label(root,"WRENCH / MASK 0.5.1",28,ACCENT);label(root,"Свои эмоции. Одним нажатием.",15,INK);
        status=label(root,"Очки не подключены",18,INK);details=label(root,"Сначала закрой Shining Glasses и nRF Connect.",13,0xffa6b5c5);
        LinearLayout connectRow=row(root);button(connectRow,"Подключить",v->{preserveMemoryConnection=false;connect();});button(connectRow,"Отключить",v->requestDisconnect());
        preview=new PixelView(this,false);root.addView(preview,new LinearLayout.LayoutParams(-1,dp(135)));requested=pattern(5);preview.setPixels(requested);
        emgStatus = label(root, "EMG не подключён", 15, INK);
        emg = new EmgClient(this, adapter, new EmgClient.Listener() {
            public void status(String text) {
                lastAutoFace = -1;
                emgStatus.setText(text);
            }
            public void sample(boolean smile, int envelope) {
                emgStatus.setText("EMG • " + (smile ? "улыбка" : "покой") + " • " + envelope);
                if (!sessionActive || !ready || !smileControl.isChecked()) return;
                int face = smile ? 1 : 5;
                if (face == lastAutoFace) return;
                emgApplying = true;
                try { select(pattern(face), names[face]); lastAutoFace = face; }
                finally { emgApplying = false; }
            }
        });
        LinearLayout emgRow = row(root);
        button(emgRow, "Подключить EMG", v -> {
            if (!permissions()) {
                Toast.makeText(this, "Сначала подключи очки и разреши Bluetooth", Toast.LENGTH_LONG).show();
                return;
            }
            stopScan();
            emg.connect();
        });
        button(emgRow, "Отключить EMG", v -> emg.close("EMG отключён"));
        smileControl = new Switch(this);
        smileControl.setText("Улыбка → Радость / Покой → Крестики");
        smileControl.setTextColor(INK);
        root.addView(smileControl);
        smileControl.setOnCheckedChangeListener((v, checked) -> { lastAutoFace = -1; setControlSession(checked); updateMotionScreen();
        });
        label(root, "Ручной выбор выключает EMG. Для пульта оставляй приложение открытым и экран включённым.", 12, INK);
        remoteStatus = label(root, "Пульт не подключён", 15, INK);
        remote = new RemoteClient(this, adapter, new RemoteClient.Listener() {
            public void status(String text) { remoteStatus.setText(text); }
            public void connected(boolean value) {
                remoteConnected = value;
                updateMotionScreen();
            }
            public void pressed(int button) { applyRemoteButton(button); }
        });
        LinearLayout remoteRow = row(root);
        button(remoteRow, "Подключить пульт", v -> {
            if (!permissions()) {
                Toast.makeText(this, "Сначала разреши Bluetooth при подключении очков", Toast.LENGTH_LONG).show();
                return;
            }
            stopScan();
            remote.connect();
        });
        button(remoteRow, "Отключить пульт", v -> remote.close("Пульт отключён"));
        label(root, "КНОПКИ ПУЛЬТА — можно изменить назначения", 13, ACCENT);
        String[] actions = Arrays.copyOf(names, names.length + 1);
        actions[names.length] = "Включить / выключить EMG";
        for (int i = 0; i < remoteActions.length; i++) {
            final int key = i;
            int saved = getPreferences(0).getInt("remoteActionV2_" + i, remoteActions[i]);
            remoteActions[i] = saved >= 0 && saved <= names.length ? saved : remoteActions[i];
            LinearLayout line = row(root);
            label(line, "К" + (i + 1) + "  ", 15, INK);
            Spinner choice = new Spinner(this);
            ArrayAdapter<String> items = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, actions);
            choice.setAdapter(items);
            choice.setSelection(remoteActions[i]);
            line.addView(choice, new LinearLayout.LayoutParams(0, -2, 1));
            choice.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    if (view instanceof TextView) ((TextView) view).setTextColor(INK);
                    remoteActions[key] = position;
                    getPreferences(0).edit().putInt("remoteActionV2_" + key, position).apply();
                }
                public void onNothingSelected(AdapterView<?> parent) {}
            });
        }
        Switch motion = new Switch(this);
        motion.setText("Мерцание контура");
        motion.setTextColor(INK);
        motion.setPadding(dp(4), dp(10), dp(4), dp(10));
        motionEnabledV1 = getPreferences(0).getBoolean("motionEnabledV1", false);
        motion.setChecked(motionEnabledV1);
        root.addView(motion);
        motion.setOnCheckedChangeListener((button, enabled) -> {
            motionEnabledV1 = enabled;
            getPreferences(0).edit().putBoolean("motionEnabledV1", enabled).apply();
            if (enabled) scheduleMotion();
            else cancelMotion();
        });
        motionDistance = getPreferences(0).getInt("motionDistance", 1);
        motionIntervalMs = getPreferences(0).getInt("motionIntervalMs", 5000);
        label(root, "На контуре меняются 2 или 4 точки. Часто — пауза 1,5 с, редко — 5 с.", 12, INK);
        LinearLayout subtle = row(root);
        button(subtle, "Меньше / чаще", v -> setMotionPreset(1, 1500));
        button(subtle, "Меньше / реже", v -> setMotionPreset(1, 5000));
        LinearLayout stronger = row(root);
        button(stronger, "Больше / чаще", v -> setMotionPreset(2, 1500));
        button(stronger, "Больше / реже", v -> setMotionPreset(2, 5000));
        Switch speed=new Switch(this);speed.setText("Быстрый режим");speed.setTextColor(INK);speed.setPadding(dp(4),dp(10),dp(4),dp(10));fastMode=getPreferences(0).getBoolean("fastModeV2",false);speed.setChecked(fastMode);root.addView(speed);speed.setOnCheckedChangeListener((b,on)->{fastMode=on;getPreferences(0).edit().putBoolean("fastModeV2",on).apply();});label(root,"Если появляются пропуски или старая картинка, выключи быстрый режим и нажми «Восстановить рисунок».",12,0xffa6b5c5);label(root,"ВЫРАЖЕНИЯ",13,ACCENT);
        for(int r=0;r<(names.length+1)/2;r++){LinearLayout line=row(root);for(int c=0;c<2;c++){final int id=r*2+c;if(id>=names.length)break;Button b=button(line,names[id],v->select(pattern(id),names[id]));emotionButtons.add(b);}}
        label(root,"МОИ ЭМОЦИИ",13,ACCENT);label(root,"Нажми — показать. Удерживай — изменить рисунок.",13,0xffa6b5c5);
        for(int r=0;r<2;r++){LinearLayout line=row(root);for(int c=0;c<2;c++){final int slot=r*2+c;Button b=button(line,"Своя "+(slot+1),v->{boolean[] p=load(slot);if(p==null)edit(slot);else select(p,"Своя "+(slot+1));});b.setOnLongClickListener(v->{edit(slot);return true;});emotionButtons.add(b);}}
        button(root,"Очистить экран",v->select(new boolean[432],"Пустой экран"));button(root,"Восстановить рисунок",v->{resyncNeeded=true;select(requested,requestedName);});
        label(root,"Тестовая версия 0.5.1 • панель 36 × 12",12,0xffa6b5c5);
        label(root,"Управление яркостью отключено. Сначала проверь выражения в обычном режиме; затем можно попробовать быстрый.",12,0xffa6b5c5);
        updateEnabled();
    }
    private void setControlSession(boolean checked) {
        if (checked) {
            if (!permissions() || !ready) {
                smileControl.setChecked(false);
                Toast.makeText(this, "Сначала подключи очки", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                Intent intent = new Intent(this, ControlSessionService.class);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
                else startService(intent);
                sessionActive = true;
                reconnectGlasses = true;
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 8);
            } catch (Exception error) {
                smileControl.setChecked(false);
                emgStatus.setText("Ошибка фонового управления: " + error.getMessage());
            }
        } else {
            sessionActive = false;
            reconnectGlasses = false;
            main.removeCallbacks(reconnect);
            stopService(new Intent(this, ControlSessionService.class));
        }
    }
    private void applyRemoteButton(int button) {
        if (button < 0 || button >= remoteActions.length) return;
        if (!ready) {
            remoteStatus.setText("К" + (button + 1) + ": сначала подключи очки");
            return;
        }
        int action = remoteActions[button];
        if (action == names.length) {
            smileControl.setChecked(!smileControl.isChecked());
            remoteStatus.setText("К" + (button + 1) + ": EMG " + (smileControl.isChecked() ? "включён; датчик подключается отдельно" : "выключен"));
        } else {
            select(pattern(action), names[action]);
            remoteStatus.setText("К" + (button + 1) + ": " + names[action]);
        }
    }
    void setMotionPreset(int distance, int intervalMs) {
        motionDistance = distance;
        motionIntervalMs = intervalMs;
        getPreferences(0).edit().putInt("motionDistance", distance)
                .putInt("motionIntervalMs", intervalMs).apply();
        cancelMotion();
        scheduleMotion();
        Toast.makeText(this, (distance == 1 ? "2 точки" : "4 точки") + " / " + (intervalMs == 1500 ? "чаще" : "реже")
                + (motionEnabledV1 ? "" : " — включи «Мерцание контура»"), Toast.LENGTH_SHORT).show();
    }
    int dp(float x){return (int)(getResources().getDisplayMetrics().density*x+.5f);}
    TextView label(LinearLayout parent,String text,int size,int color){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);v.setPadding(0,dp(9),0,dp(9));parent.addView(v);return v;}
    LinearLayout row(LinearLayout parent){LinearLayout r=new LinearLayout(this);parent.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
    Button button(LinearLayout parent,String title,View.OnClickListener click){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextColor(INK);b.setTextSize(15);GradientDrawable d=new GradientDrawable();d.setColor(PANEL);d.setCornerRadius(dp(12));b.setBackground(d);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(parent.getOrientation()==LinearLayout.VERTICAL?-1:0,dp(54),parent.getOrientation()==LinearLayout.VERTICAL?0:1);p.setMargins(dp(3),dp(5),dp(3),dp(5));parent.addView(b,p);b.setOnClickListener(click);return b;}
    void updateEnabled(){for(Button b:emotionButtons)b.setAlpha(ready?1:.72f);}
    boolean permissions(){if(Build.VERSION.SDK_INT>=31)return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED;return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    void connect(){
        if(adapter==null){status.setText("Bluetooth LE недоступен");return;}
        if(!permissions()){requestPermissions(Build.VERSION.SDK_INT>=31?new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT}:new String[]{Manifest.permission.ACCESS_FINE_LOCATION},7);return;}
        if(!adapter.isEnabled()){status.setText("Включи Bluetooth и нажми «Подключить»");startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));return;}
        disconnect("Поиск очков…");found.clear();deviceList=new LinearLayout(this);deviceList.setOrientation(1);deviceList.setPadding(dp(12),dp(8),dp(12),dp(8));
        ScrollView listScroll=new ScrollView(this);listScroll.addView(deviceList);
        scanDialog=new AlertDialog.Builder(this).setTitle("Выбери свои LED-очки").setMessage("Поиск 12 секунд. Очки должны быть включены.").setView(listScroll).setNegativeButton("Закрыть",(d,w)->stopScan()).create();scanDialog.setOnDismissListener(d->stopScan());scanDialog.show();
        scanner=adapter.getBluetoothLeScanner();if(scanner==null){status.setText("Не удалось начать поиск");return;}
        try{scanning=true;scanner.startScan(null,new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),scanCallback);main.postDelayed(()->{stopScan();if(found.isEmpty())status.setText("Очки не найдены. Проверь питание и разрешения.");},12000);}catch(Exception e){scanning=false;status.setText("Ошибка поиска: "+e.getMessage());}
    }
    final ScanCallback scanCallback=new ScanCallback(){@Override public void onScanResult(int t,ScanResult r){main.post(()->{
        if(!scanning)return; BluetoothDevice d=r.getDevice();String name=r.getScanRecord()==null?null:r.getScanRecord().getDeviceName();if(name==null)try{name=d.getName();}catch(SecurityException e){return;}
        if(name==null||!name.toUpperCase(Locale.ROOT).contains("GLASS")||!found.add(d.getAddress()))return;
        final String title=name;Button b=button(deviceList,title,v->{stopScan();scanDialog.dismiss();open(d,title);});b.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(58)));
    });}@Override public void onScanFailed(int error){main.post(()->{scanning=false;status.setText("Ошибка поиска Bluetooth: "+error);});}};
    void stopScan(){if(scanning&&scanner!=null){try{scanner.stopScan(scanCallback);}catch(Exception ignored){}}scanning=false;}
    void open(BluetoothDevice d,String name){lastGlasses=d;lastGlassesName=name;disconnect("Подключение к "+name+"…");deviceName=name;try{gatt=d.connectGatt(this,false,callback,BluetoothDevice.TRANSPORT_LE);final BluetoothGatt expected=gatt;main.postDelayed(()->{if(gatt==expected&&!ready)disconnect("Подключение не завершилось. Закрой другие приложения очков и повтори.");},20000);}catch(Exception e){disconnect("Ошибка подключения: "+e.getMessage());}}
    final BluetoothGattCallback callback=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt g,int s,int state){main.post(()->{if(g!=gatt){g.close();return;}if(s!=BluetoothGatt.GATT_SUCCESS||state==BluetoothProfile.STATE_DISCONNECTED){disconnect("Соединение потеряно ("+s+"). Нажми «Подключить».");return;}if(state==BluetoothProfile.STATE_CONNECTED){status.setText("Проверка сервисов…");if(!g.discoverServices())disconnect("Не удалось запросить сервисы");}});}
        @Override public void onServicesDiscovered(BluetoothGatt g,int s){main.post(()->{if(g!=gatt)return;BluetoothGattService service=g.getService(Protocol.SERVICE);command=service==null?null:service.getCharacteristic(Protocol.COMMAND);draw=service==null?null:service.getCharacteristic(Protocol.DRAW);if(s!=0||command==null||draw==null){disconnect("Эти очки не поддерживают проверенный протокол");return;}if((command.getProperties()&(BluetoothGattCharacteristic.PROPERTY_WRITE|BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE))==0||(draw.getProperties()&(BluetoothGattCharacteristic.PROPERTY_WRITE|BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE))==0){disconnect("Нет доступного режима записи");return;}ready=true;current=new boolean[432];resyncNeeded=true;try{g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);}catch(Exception ignored){}updateEnabled();if(preserveMemoryConnection){memoryProbe=true;status.setText(deviceName+" • подключено к памяти");details.setText("Рисунок при подключении не отправлялся. Можно запустить сохранённый набор.");}else{beginFrame();}});}
        @Override public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic c,int s){main.post(()->{if(g!=gatt||!inFlight)return;main.removeCallbacks(writeTimeout);inFlight=false;if(s!=0){disconnect("Ошибка отправки ("+s+"). Подключись снова.");return;}sent++;int wait=activePacket==null?8:activePacket.delay;activePacket=null;main.postDelayed(()->{if(g==gatt&&ready)pump();},wait);});}
    };
    final Runnable writeTimeout=()->{if(inFlight)disconnect("Очки не подтвердили запись. Подключись снова.");};
    void select(boolean[] p,String name){if(!emgApplying && smileControl!=null)smileControl.setChecked(false);memoryProbe=false;main.removeCallbacks(startMotion);main.removeCallbacks(endMotion);motionActive=false;requested=p.clone();requestedName=name;preview.setPixels(p);if(!ready){details.setText("Выбрано: "+name+". Подключи очки для отправки.");return;}if(target==null&&!inFlight&&queue.isEmpty())beginFrame();}
    void beginFrame() {
        beginFrame(requested, requestedName, false);
    }

    private void beginFrame(boolean[] image, String name, boolean incremental) {
        frameFast = fastMode || sessionActive || remoteConnected;
        frameReset = resyncNeeded;
        frameStarted = SystemClock.elapsedRealtime();
        target = image.clone();
        sendingName = name;
        queue.addAll(incremental && !frameReset
                ? Protocol.drawChanges(current, target, !sessionActive, true)
                : Protocol.frame(target, frameFast, frameReset));
        current = new boolean[432];
        resyncNeeded = false;
        sent = 0;
        total = queue.size();
        pump();
    }
    @SuppressWarnings("deprecation") void pump(){
        if(!ready||gatt==null||inFlight)return;
        if(queue.isEmpty()){

            if(target!=null){current=target;target=null;status.setText(deviceName+" • подключено");details.setText("Передано: "+sendingName+" • "+(SystemClock.elapsedRealtime()-frameStarted)+" мс");}
            if (memoryProbe) return;
            if (motionActive) {
                main.postDelayed(endMotion, MOTION_HOLD_MS);
            } else if (resyncNeeded || !Arrays.equals(current, requested)) {
                beginFrame();
            } else {
                scheduleMotion();
            }
            return;
        }
        Write p=queue.removeFirst();activePacket=p;BluetoothGattCharacteristic ch=p.control?command:draw;int writeType=(p.control||frameFast)&&(ch.getProperties()&BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0?BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE:((ch.getProperties()&BluetoothGattCharacteristic.PROPERTY_WRITE)!=0?BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT:BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
        inFlight=true;details.setText("Отправка: "+sendingName+" • "+sent+"/"+total);
        try{boolean ok;if(Build.VERSION.SDK_INT>=33)ok=gatt.writeCharacteristic(ch,p.bytes,writeType)==BluetoothStatusCodes.SUCCESS;else{ch.setWriteType(writeType);ch.setValue(p.bytes);ok=gatt.writeCharacteristic(ch);}if(!ok){inFlight=false;disconnect("Bluetooth отклонил запись. Подключись снова.");return;}main.postDelayed(writeTimeout,4000);}catch(Exception e){inFlight=false;disconnect("Ошибка записи: "+e.getMessage());}
    }
    void requestDisconnect(){if(smileControl!=null)smileControl.setChecked(false);disconnect("Отключено");}
    void disconnect(String message){lastAutoFace=-1;main.removeCallbacks(reconnect);if(reconnectGlasses && sessionActive)main.postDelayed(reconnect,5000);memoryProbe=false;main.removeCallbacks(startMotion);main.removeCallbacks(endMotion);motionActive=false;stopScan();ready=false;updateMotionScreen();inFlight=false;activePacket=null;queue.clear();target=null;main.removeCallbacks(writeTimeout);BluetoothGatt old=gatt;gatt=null;if(old!=null){try{old.disconnect();old.close();}catch(Exception ignored){}}command=draw=null;if(status!=null){status.setText(message);details.setText("Рисунок на очках может остаться после отключения.");updateEnabled();}}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] values){super.onRequestPermissionsResult(r,p,values);if(r==7){if(permissions())connect();else status.setText("Для подключения разреши доступ к ближайшим устройствам");}}
    @Override protected void onDestroy(){sessionActive=false;reconnectGlasses=false;stopService(new Intent(this,ControlSessionService.class));if(emg!=null)emg.close("EMG отключён");if(remote!=null)remote.close("Пульт отключён");disconnect("Отключено");main.removeCallbacksAndMessages(null);super.onDestroy();}
    void playbackSpeedTest() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(1);
        box.setPadding(dp(12), dp(8), dp(12), dp(8));
        label(box, "Заранее загрузи две картинки одним набором через Shining Glasses. Закрой его, подключись здесь. Нажми запуск, затем сравни значения скорости, наблюдая очки по 10 секунд.", 14, INK);
        label(box, "Это проверка команды скорости текста на сохранённых DIY-кадрах. Значения являются кодами команды. Их действие и направление изменения скорости пока неизвестны.", 13, INK);
        button(box, "1. Запустить сохранённый набор", v -> sendMemoryProbe(2));
        for (int value : new int[]{1, 10, 50, 100}) {
            final int speed = value;
            button(box, "Проверить значение " + speed, v -> sendPlaybackSpeed(speed));
        }
        button(box, "Вернуть значение 50", v -> sendPlaybackSpeed(50));
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.addView(box);
        new AlertDialog.Builder(this).setTitle("Скорость сохранённых кадров")
                .setView(scroll).setNegativeButton("Закрыть", (d, w) -> {
                    if (memoryProbe && ready) {
                        resyncNeeded = true;
                        select(requested, requestedName);
                    }
                }).setCancelable(false).show();
    }

    void sendPlaybackSpeed(int value) {
        if (!ready || !memoryProbe) {
            Toast.makeText(this, "Сначала подключи очки и запусти сохранённый набор", Toast.LENGTH_SHORT).show();
            return;
        }
        if (inFlight || target != null || !queue.isEmpty()) {
            Toast.makeText(this, "Дождись завершения передачи", Toast.LENGTH_SHORT).show();
            return;
        }
        frameFast = false;
        frameStarted = SystemClock.elapsedRealtime();
        sendingName = "Проверка скорости " + value;
        target = current.clone();
        queue.add(new Write(true, Protocol.playbackSpeedProbe(value), 150));
        sent = 0;
        total = queue.size();
        pump();
    }

    void savedFrameTest() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(1);
        box.setPadding(dp(12), dp(8), dp(12), dp(8));
        label(box, "Сначала выбери нашу эмоцию и дождись передачи. Нажимай шаги по очереди. После каждого смотри на очки несколько секунд.", 14, INK);
        label(box, "Тест сохранит текущий рисунок в рабочей памяти очков. Он может заменить ранее сохранённый рабочий рисунок. Результат появится только на очках.", 13, INK);
        button(box, "1. Сохранить текущую эмоцию", v -> sendMemoryProbe(0));
        button(box, "2. Заводская картинка", v -> sendMemoryProbe(1));
        button(box, "3. Вызвать сохранённую", v -> sendMemoryProbe(2));
        button(box, "4. Вернуться в редактор", v -> sendMemoryProbe(3));
        button(box, "Восстановить нашу эмоцию", v -> {
            resyncNeeded = true;
            select(requested, requestedName);
        });
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.addView(box);
        new AlertDialog.Builder(this).setTitle("Проверка памяти")
                .setView(scroll).setNegativeButton("Закрыть", (d, w) -> {
                    if (memoryProbe && ready) {
                        resyncNeeded = true;
                        select(requested, requestedName);
                    }
                }).setCancelable(false).show();
    }

    void sendMemoryProbe(int step) {
        if (smileControl != null) smileControl.setChecked(false);
        if (!ready) {
            Toast.makeText(this, "Сначала подключи очки", Toast.LENGTH_SHORT).show();
            return;
        }
        if (inFlight || target != null || !queue.isEmpty()) {
            Toast.makeText(this, "Дождись завершения передачи", Toast.LENGTH_SHORT).show();
            return;
        }
        main.removeCallbacks(startMotion);
        main.removeCallbacks(endMotion);
        if (motionActive) {
            cancelMotion();
            Toast.makeText(this, "Дождись возвращения эмоции и повтори", Toast.LENGTH_SHORT).show();
            return;
        }
        memoryProbe = true;
        frameFast = false;
        frameReset = false;
        frameStarted = SystemClock.elapsedRealtime();
        sendingName = "Проверка памяти · шаг " + (step + 1);
        target = current.clone();
        if (step == 2) {
            queue.add(new Write(true, Protocol.exitEditorForPlayback(), 150));
        }
        queue.add(new Write(true, Protocol.memoryProbe(step), 350));
        sent = 0;
        total = queue.size();
        pump();
    }
    boolean[] load(int slot){String s=getPreferences(0).getString("slot"+slot,"");if(s.length()!=432)return null;boolean[] p=new boolean[432];for(int i=0;i<p.length;i++)p[i]=s.charAt(i)=='1';return p;}
    void edit(int slot){
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(10),dp(8),dp(10),dp(8));label(box,"Рисуй на всей сетке 36 × 12. Сохранение не отправляет рисунок на очки.",14,INK);
        editor=new PixelView(this,true);boolean[] old=load(slot);editor.setPixels(old==null?requested:old);box.addView(editor,new LinearLayout.LayoutParams(-1,dp(180)));
        LinearLayout controls=row(box);button(controls,"Карандаш",v->editor.erase=false);button(controls,"Ластик",v->editor.erase=true);button(controls,"Очистить",v->editor.setPixels(new boolean[432]));
        new AlertDialog.Builder(this).setTitle("Своя эмоция "+(slot+1)).setView(box).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",(d,w)->{StringBuilder s=new StringBuilder();for(boolean b:editor.pixels)s.append(b?'1':'0');getPreferences(0).edit().putString("slot"+slot,s.toString()).apply();Toast.makeText(this,"Сохранено: Своя "+(slot+1),Toast.LENGTH_SHORT).show();}).show();
    }
    boolean[] pattern(int id){return Faces.pattern(id);}
    void line(boolean[] p,int x0,int y0,int x1,int y1){Faces.line(p,x0,y0,x1,y1);}
    class PixelView extends View {
        boolean[] pixels=new boolean[432];boolean editable,erase;Paint paint=new Paint(3);float cell,ox,oy;int lastX=-1,lastY=-1;
        PixelView(Context c,boolean edit){super(c);editable=edit;setContentDescription(edit?"Редактор пикселей 36 на 12":"Предпросмотр выбранной эмоции");}
        void setPixels(boolean[] p){pixels=p.clone();invalidate();}
        @Override protected void onDraw(Canvas c){super.onDraw(c);cell=Math.min((getWidth()-dp(12))/36f,(getHeight()-dp(12))/12f);ox=(getWidth()-cell*36)/2;oy=(getHeight()-cell*12)/2;for(int y=0;y<12;y++)for(int x=0;x<36;x++){paint.setColor(pixels[y*36+x]?ACCENT:0xff25313f);float gap=Math.max(1,cell*.13f);c.drawRect(ox+x*cell+gap,oy+y*cell+gap,ox+(x+1)*cell-gap,oy+(y+1)*cell-gap,paint);}}
        @Override public boolean onTouchEvent(android.view.MotionEvent e){if(!editable)return false;int a=e.getActionMasked();if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){lastX=lastY=-1;getParent().requestDisallowInterceptTouchEvent(false);return true;}if(a==MotionEvent.ACTION_DOWN||a==MotionEvent.ACTION_MOVE){getParent().requestDisallowInterceptTouchEvent(true);int x=(int)Math.floor((e.getX()-ox)/cell),y=(int)Math.floor((e.getY()-oy)/cell);if(x>=0&&x<36&&y>=0&&y<12){if(lastX>=0){boolean[] trail=new boolean[432];line(trail,lastX,lastY,x,y);for(int i=0;i<432;i++)if(trail[i])pixels[i]=!erase;}pixels[y*36+x]=!erase;lastX=x;lastY=y;invalidate();}return true;}return true;}
    }
}



































