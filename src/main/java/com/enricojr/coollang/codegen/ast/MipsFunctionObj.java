package com.enricojr.coollang.codegen.ast;

import com.enricojr.coollang.ast.program.CoolFormal;
import com.enricojr.coollang.codegen.ast.consts.MipsBaseConst;

import java.util.ArrayList;
import java.util.List;

public class MipsFunctionObj extends MipsBaseConst {
    private ArrayList<String> commands = new ArrayList<>();
    private List<String> paramTab;

    public MipsFunctionObj(String name) {
        super(name, -1);
    }

    public MipsFunctionObj(String name, List<String> paramTab) {
        this(name);
        this.paramTab = paramTab;
    }

    public MipsFunctionObj(MipsFunctionObj mfo) {
        this(mfo.getLabel());
        this.paramTab = mfo.getParamTab();
    }

    public int findParamPos(String name) {
        return this.paramTab.indexOf(name);
    }

    public List<String> getParamTab() {
        return this.paramTab;
    }

    public void setParamTab(List<String> paramTab) {
        this.paramTab = paramTab;
    }

    public void addCommand(String command) {
        this.commands.add(command);
    }

    public String toCode() {
        StringBuilder sb = new StringBuilder();

        sb.append(this.getLabel()).append(":\n");

        return sb.toString();
    }
}
