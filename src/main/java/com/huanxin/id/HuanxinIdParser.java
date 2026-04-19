package com.huanxin.id;

public final class HuanxinIdParser {

    private HuanxinIdParser() {
    }

    public static HuanxinIdInfo parse(long id) {
        return HuanxinIdSequence.parse(id);
    }
}
