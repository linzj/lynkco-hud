package com.autonavi.amapauto.aidl;

import com.autonavi.amapauto.aidl.IJsonProtocolReceiveInterface;

// 方法顺序决定事务号（request=1, registerReceive=2, unregisterCallback=3），不可调换
interface IJsonProtocolInterface {
    void request(String client, String json);
    void registerReceive(String client, IJsonProtocolReceiveInterface callback);
    void unregisterCallback(String client, IJsonProtocolReceiveInterface callback);
}
