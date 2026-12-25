package com.autonavi.amapauto.aidl;

// 方法顺序决定事务号（received=1, receivedSync=2），不可调换
interface IJsonProtocolReceiveInterface {
    void received(String json);
    String receivedSync(String json);
}
