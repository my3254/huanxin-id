package com.huanxin.id;

import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;

public class HuanxinIdentifierGenerator implements IdentifierGenerator {

    private final HuanxinIdSequence sequence;

    public HuanxinIdentifierGenerator(HuanxinIdSequence sequence) {
        this.sequence = sequence;
    }

    @Override
    public Number nextId(Object entity) {
        return sequence.nextId();
    }
}
