package com.enricojr.coollang.codegen;

import com.enricojr.coollang.ast.AstVisitor;
import com.enricojr.coollang.ast.constants.*;
import com.enricojr.coollang.ast.expressions.*;
import com.enricojr.coollang.ast.program.*;
import com.enricojr.coollang.codegen.ast.*;
import com.enricojr.coollang.codegen.ast.consts.MipsIntConst;
import com.enricojr.coollang.codegen.ast.consts.MipsStrConst;
import com.enricojr.coollang.semantic.symboltable.SymbolTable;

import java.util.*;

public class MipsFunctionObjGenerator implements AstVisitor {
    // NOTE: In hindsight it would have been better if I added these two to the visitor method signatures
    // but it's too late to go back and refactor those I think so I'm just going to keep these here.
    // NOTE: currentClass and currentFunction are set by the various visitor methods and keep track of where in the
    // syntax tree the program is, to help with things like method name / variable name resolution
    private MipsProtObj currentClass;
    private MipsFunctionObj currentFunction;

    private MipsSymbolTable symbolTable;
    private HashMap<String, Integer> tagTable;
    private MipsClassObjTab classObjTable;
    private MipsClassNameTab classNameTable;
    private LinkedList<String> stack = new LinkedList<>();
    private int constCounter = 1;
    private int labelCounter = 1;

    public MipsFunctionObjGenerator(
            MipsSymbolTable symbols,
            HashMap<String, Integer> tags,
            MipsClassObjTab classObjTable,
            MipsClassNameTab classNameTable
    ) {
        this.symbolTable = symbols;
        this.tagTable = tags;
        this.classObjTable = classObjTable;
        this.classNameTable = classNameTable;
    }

    private String generateNewLabel() {
        String label = String.format("label%s", this.labelCounter);
        this.labelCounter += 1;
        return label;
    }

    @Override
    public void visitCoolAtMethodDispatch(CoolAtMethodDispatch camd) {

    }

    @Override
    public void visitCoolAttribute(CoolAttribute ca) {
        // TODO: revisit this - the initexpression should leave its result in $a0 at which point it should be loaded into a slot
        // but should it done in this method or in the class method?
        if (ca.getInitExpression() == null) {
            // do I even need this?
            this.stack.push("");
        } else {
            StringBuilder sb = new StringBuilder();
            CoolExpr ce = ca.getInitExpression();
            ce.accept(this);

            CoolIdentifier ci = ca.getTypeName();
            int offset = (this.currentClass.findAttribPos(ci.getValueString()) + 3) * 4;
            sb.append("# load attribute ").append(ca.getIdentifier().getValueString());
            sb.append("lw $a0 ").append(offset).append("($s0)\n");
        }
    }

    @Override
    public void visitCoolAssign(CoolAssign cas) {
        StringBuilder sb = new StringBuilder();
        CoolIdentifier id = cas.getName();
        // note: + 3 is to account for the fact that attribs start at the 3rd word in the prototype.
        int offset = (this.currentClass.findAttribPos(id.getValueString()) + 3) * 4;

        CoolExpr expr = cas.getExpression();
        expr.accept(this);

        sb.append("sw $a0").append(offset).append("($s0)\n");
        this.stack.push(sb.toString());
    }

    @Override
    public void visitCoolBinaryOp(CoolBinaryOp cbo) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Binary Operation: ").append(cbo);
        CoolBinaryOp.OPERATOR op = cbo.getOp();
        switch(op) {
            case CoolBinaryOp.OPERATOR.ADD -> {
                CoolExpr lh = cbo.getLhs();
                // both lh.accept() and rh.accept() should leave the result in $a0
                lh.accept(this);
                sb.append(this.stack.pop());
                // note that it's always 12($a0) because $a0 is an Int _object_
                // and the actual value we need to add is in the third slot
                sb.append("lw $t1 12($a0)\n");

                CoolExpr rh = cbo.getRhs();
                rh.accept(this);
                sb.append(this.stack.pop());
                sb.append("lw $t2 12($a0)\n");

                // if I got this right then Object.copy should place a new empty Int in $a0.
                sb.append("jal Object.copy\n");
                sb.append("add $t1 $t1 $t2\n");

                sb.append("sw $t1 12($a0)\n");
            }
            case CoolBinaryOp.OPERATOR.SUB -> {
                CoolExpr lh = cbo.getLhs();
                // both lh.accept() and rh.accept() should leave the result in $a0
                lh.accept(this);
                sb.append(this.stack.pop());
                // note that it's always 12($a0) because $a0 is an Int _object_
                // and the actual value we need to add is in the third slot
                sb.append("lw $t1 12($a0)\n");

                CoolExpr rh = cbo.getRhs();
                rh.accept(this);
                sb.append(this.stack.pop());
                sb.append("lw $t2 12($a0)\n");

                // if I got this right then Object.copy should place a new empty Int in $a0.
                sb.append("jal Object.copy\n");
                sb.append("sub $t1 $t1 $t2\n");

                sb.append("sw $t1 12($a0)\n");
            }
            case CoolBinaryOp.OPERATOR.MUL -> {
                CoolExpr lh = cbo.getLhs();
                // both lh.accept() and rh.accept() should leave the result in $a0
                lh.accept(this);
                sb.append(this.stack.pop());
                // note that it's always 12($a0) because $a0 is an Int _object_
                // and the actual value we need to add is in the third slot
                sb.append("lw $t1 12($a0)\n");

                CoolExpr rh = cbo.getRhs();
                rh.accept(this);
                sb.append(this.stack.pop());
                sb.append("lw $t2 12($a0)\n");

                // if I got this right then Object.copy should place a new empty Int in $a0.
                sb.append("jal Object.copy\n");
                sb.append("mul $t1 $t1 $t2\n");

                sb.append("sw $t1 12($a0)\n");
            }
            // NOTE: keep an eye on this one
            case CoolBinaryOp.OPERATOR.DIV -> {
                CoolExpr lh = cbo.getLhs();
                // both lh.accept() and rh.accept() should leave the result in $a0
                lh.accept(this);
                sb.append(this.stack.pop());
                // note that it's always 12($a0) because $a0 is an Int _object_
                // and the actual value we need to add is in the third slot
                sb.append("lw $t1 12($a0)\n");

                CoolExpr rh = cbo.getRhs();
                rh.accept(this);
                sb.append(this.stack.pop());
                sb.append("lw $t2 12($a0)\n");

                // if I got this right then Object.copy should place a new empty Int in $a0.
                sb.append("jal Object.copy\n");
                sb.append("div $t1 $t1 $t2\n");

                sb.append("sw $t1 12($a0)\n");
            }
            case CoolBinaryOp.OPERATOR.EQ -> {
                // - objects to be compared go in $t1 and $t2
                // - label to be called is "equality_test"
                // - bool_true and bool_false need to be loaded in
                // $a0 and $a1 respectively BEFORE calling equality_test.
                // - equality_test will either keep $a0 as is or replace it with
                // $a1 , either case the result will be in $a0
                CoolExpr lh = cbo.getLhs();
                lh.accept(this);
                sb.append(this.stack.pop());
                sb.append("move $t1 $a0\n");

                CoolExpr rh = cbo.getRhs();
                rh.accept(this);
                sb.append(this.stack.pop());
                sb.append("move $t2 $a0\n");

                sb.append("la $a0 bool_const1\n");
                sb.append("la $a1 bool_const0\n");

                String label = this.generateNewLabel();
                sb.append("beq $t1 $t2 ").append(label).append("\n");

                sb.append("jal equality_test\n");
                sb.append(label).append(":\n");
                sb.append("move $a0 $s0\n");
            }
            case CoolBinaryOp.OPERATOR.LT -> {
                CoolExpr lh = cbo.getLhs();
                lh.accept(this);
                sb.append(this.stack.pop());
                sb.append("move $t1 $a0\n");

                CoolExpr rh = cbo.getRhs();
                rh.accept(this);
                sb.append(this.stack.pop());
                sb.append("move $t2 $a0\n");
                // load true into $a0
                sb.append("la $a0 bool_const1\n");

                String label = this.generateNewLabel();
                // if $t1 < $t2 execution jumps to the label and proceeds from there
                sb.append("blt $t1 $t2 ").append(label).append("\n");
                // if not load false into $a0.
                sb.append("la $a0 bool_const0\n");

                sb.append(label).append(":\n");
                sb.append("move $a0 $s0\n");
            }
            case CoolBinaryOp.OPERATOR.LTE -> {
                CoolExpr lh = cbo.getLhs();
                lh.accept(this);
                sb.append(this.stack.pop());
                sb.append("move $t1 $a0\n");

                CoolExpr rh = cbo.getRhs();
                rh.accept(this);
                sb.append(this.stack.pop());
                sb.append("move $t2 $a0\n");
                // load true into $a0
                sb.append("la $a0 bool_const1\n");

                String label = this.generateNewLabel();

                // if $t1 < $t2 execution jumps to the label and proceeds from there
                sb.append("ble $t1 $t2 ").append(label).append("\n");
                // if not load false into $a0.
                sb.append("la $a0 bool_const0\n");

                sb.append(label).append(":\n");
                sb.append("move $a0 $s0\n");
            }
            case CoolBinaryOp.OPERATOR.GT -> {
                CoolExpr lh = cbo.getLhs();
                lh.accept(this);
                sb.append(this.stack.pop());
                sb.append("move $t1 $a0\n");

                CoolExpr rh = cbo.getRhs();
                rh.accept(this);
                sb.append(this.stack.pop());
                sb.append("move $t2 $a0\n");
                // load true into $a0
                sb.append("la $a0 bool_const1\n");

                String label = this.generateNewLabel();

                // if $t1 < $t2 execution jumps to the label and proceeds from there
                sb.append("bgt $t1 $t2 ").append(label).append("\n");
                // if not load false into $a0.
                sb.append("la $a0 bool_const0\n");

                sb.append(label).append(":\n");
                sb.append("move $a0 $s0\n");
            }
            case CoolBinaryOp.OPERATOR.GTE -> {
                CoolExpr lh = cbo.getLhs();
                lh.accept(this);
                sb.append(this.stack.pop());
                sb.append("move $t1 $a0\n");

                CoolExpr rh = cbo.getRhs();
                rh.accept(this);
                sb.append(this.stack.pop());
                sb.append("move $t2 $a0\n");
                // load true into $a0
                sb.append("la $a0 bool_const1\n");

                String label = this.generateNewLabel();

                // if $t1 < $t2 execution jumps to the label and proceeds from there
                sb.append("bge $t1 $t2 ").append(label).append("\n");
                // if not load false into $a0.
                sb.append("la $a0 bool_const0\n");

                sb.append(label).append(":\n");
                sb.append("move $a0 $s0\n");
            }
        }

        this.stack.push(sb.toString());
    }

    @Override
    public void visitCoolBlock(CoolBlock cb) {
        for (CoolExpr ce : cb.getExpressions()) {
            ce.accept(this);
        }
    }

    @Override
    public void visitCoolCase(CoolCase cca) {
        // NOTE: case is used for runtime type checking
        // remember that for any class A, if C extends A then "C is A" for the purposes of
        // type checking.
        // NOTE: class tags are now assigned in DFS order such that children will always have tags >= the parent tag
        // so the MIPS ASM needs to check tags in descending order such that subclasses are checked before the parent
        // i.e. least specific to most specific
        StringBuilder sb = new StringBuilder();
        String notVoidLabel = this.generateNewLabel();

        // make sure self is in $a0, call case_abort 2 on void
        sb.append("# check if $a0 is void and abort if true\n");
        sb.append("bne $a0 $zero ").append(notVoidLabel).append("\n");
        sb.append("la $a0 filename\n");
        sb.append("li $t1 1\n");
        sb.append("jal _case_abort2\n");

        // NOTE: remember that expr will leave result in $a0
        CoolExpr expr = cca.getPredicate();
        expr.accept(this);
        sb.append("# case branch pred test (jumps here if $a0 isn't void): \n");
        sb.append(notVoidLabel).append(":\n");
        sb.append(this.stack.pop());
        // NOTE: remember that expr will leave result in $a0
        sb.append("# load class tag\n");
        sb.append("lw $t2 0($a0)\n");

        for (CoolCaseBranch ccb : cca.getBranches()) {
            ccb.accept(this);
            sb.append(this.stack.pop());
        }

        this.stack.push(sb.toString());
    }

    @Override
    public void visitCoolCaseBranch(CoolCaseBranch ccb) {
        SymbolTable current = ccb.getSymbols();
        StringBuilder sb = new StringBuilder();
        String predTestLabel = this.generateNewLabel();

        // man this is gonna suck
        CoolIdentifier targetIdentifier = ccb.getFormal().getType();
        CoolClass targetClass = current.getSymbolType(targetIdentifier);

        // NOTE: given a class A, from which B and C inherit both B and C <= A.
        // given that, the class tags are assigned DFS such that A <= B <= C
        // so we need to define the acceptable range of id to test against.
        // i.e. if the check is `n : C => ...` and A, B, C are 2, 3, 4 respectively
        // then the code gen needs to generate code that checks for C first, then B, then A
        // in other words most specific to least specific
        List<CoolClass> chain = targetClass.getClassChain();

        // now go down the chain and test
    }

    @Override
    public void visitCoolClass(CoolClass cc) {
        this.currentClass = ((MipsProtObj) this.symbolTable.getSymbol(cc.getNameString() + "_protObj"));

        MipsFunctionObj classInit = new MipsFunctionObj(cc.getNameString() + "_init");

        // generate _init function passing in each attribute
        // if it has an init expression.
        // _init function has to invoke the constructor for the parent
        classInit.addCommand("# entry procedure\n");
        classInit.addCommand("addiu $sp $sp -12");
        classInit.addCommand("sw $fp 12($sp)");
        classInit.addCommand("sw $s0 8($sp)");
        classInit.addCommand("sw $ra 4($sp)");
        classInit.addCommand("addiu $fp $sp 4");
        // move $a0 (self) into $s0 so that the parent constructor can use $a0 for whatever it needs ...
        classInit.addCommand("move $s0 $a0");

        String parentInit = cc.getParentNameString() + "_init";
        classInit.addCommand("# invoke parent constructor \n");
        classInit.addCommand("jal " + parentInit);
        // ... and restore when complete so that $a0 (self) can be used as the argument for attribute init
        classInit.addCommand("move $a0 $s0");

        for (CoolAttribute ca : cc.getAttributes()) {
            ca.accept(this);
            classInit.addCommand(this.stack.pop());
        }

        // NOTE: it appears that my earlier assumption may have been false, the way the ASM is
        // structured kinda misled me into thinking that this would be moved into a branch or something
        // when in fact it can be pasted at the end of a function / class and would work fine.
        classInit.addCommand("# Exit procedure \n");
        // TODO: seems like this belongs in the code gen for the case statement, but moving it there may break something else
        classInit.addCommand("move $a0 $s0\n");
        classInit.addCommand("lw $fp 12($sp)");
        classInit.addCommand("lw $s0 8($sp)");
        classInit.addCommand("lw $ra 4($sp)");
        classInit.addCommand("addiu $sp $sp 12");
        classInit.addCommand("jr $ra");

        this.symbolTable.putSymbol(classInit.getLabel(), classInit);

        // generate the code for the individual methods
        for (CoolMethod cm : cc.getMethods()) {
            cm.accept(this);
        }

        for (CoolClass child : cc.getChildren()) {
            child.accept(this);
        }
    }

    @Override
    public void visitCoolDotMethodDispatch(CoolDotMethodDispatch cdmd) {
        StringBuilder sb = new StringBuilder();

        // TODO: the last argument needs to be pushed first! refactor this and the other method dispatch
        ArrayList<CoolExpr> arguments = cdmd.getArguments();
        Collections.reverse(arguments);

        for (CoolExpr ce : arguments) {
            ce.accept(this);
            sb.append(this.stack.pop());
            sb.append("sw $a0 0($sp)\n");
            sb.append("addiu $sp $sp -4\n");
        }

        // load protObj for the target class, shoudld leave it in $a0
        CoolExpr targetClassExpr = cdmd.getClassName();
        targetClassExpr.accept(this);
        sb.append(this.stack.pop());

        String labelName = String.format("label%s", this.labelCounter);
        sb.append("# if $a0 is somehow $zero (i.e. void) then we abort instead");
        sb.append("bne $a0 $zero ").append(labelName);
        sb.append("la $a0 filename\n");
        sb.append("li $t1 1\n");
        sb.append("jal _dispatch_abort\n");

        // load dispatch table for the class
        sb.append(labelName).append(":\n");
        sb.append("lw $t1 8($a0)\n");

        // this loads the protObj too but its for the code generator
        CoolIdentifier methodName = cdmd.getMethodName();
        CoolClass targetClass = targetClassExpr.getComputedType();
        MipsProtObj targetProtObj = this.symbolTable.findProtObj(targetClass.getNameString() + "_protObj");
        int offset = targetProtObj.findMethodPos(methodName.getValueString()) * 4;

        sb.append("lw $t1 ").append(offset).append("($a0)\n");
        sb.append("jalr $t1\n");

        this.stack.push(sb.toString());
    }

    @Override
    public void visitCoolExpr(CoolExpr ce) {

    }

    @Override
    public void visitCoolFormal(CoolFormal cf) {

    }

    @Override
    public void visitCoolIf(CoolIf cif) {

    }

    @Override
    public void visitCoolInstantiate(CoolInstantiate ci) {
        // "new Bazz" ->
        //        la	$a0 Bazz_protObj
        //        jal	Object.copy
        //        jal	Bazz_init
        //        # this last bit maybe needs to be outside the instantiate visitor
        //        sw	$a0 12($s0)
        StringBuilder sb = new StringBuilder();
        String targetClass = ci.getIdentifier().getValueString();
        sb.append("# new ").append(targetClass).append("\n");
        sb.append("la ").append(targetClass).append("_protObj\n");
        sb.append("jal Object.copy\n");
        // $a0 holds result
        sb.append("jal ").append(targetClass).append("_init\n");

        this.stack.push(sb.toString());
    }

    @Override
    public void visitCoolIsVoid(CoolIsVoid civ) {

    }

    @Override
    public void visitCoolLet(CoolLet cl) {
        // NOTE: generated code seems to store let vars in the temp
        // registers $s1 - $s6
        // - I wonder if I can simulate the same thing by pushing onto the stack
        // so I don't run out of registers
        // - use $fp as the basis for offset? or just stack pointer
        // nested let can be handled by...?
        // - official compiler seems to use $s1 to $s6 and then pushes onto the stack
        // if I use the stack the let will need to pop the contents off the stack as well
        // solution: raise all the vars to the function so I don't need to worry about the recursion
        StringBuilder sb = new StringBuilder();
        ArrayList<CoolAttribute> localVars = cl.getAttributes();
        ArrayList<String> existingParams = new ArrayList<>(this.currentFunction.getParamTab());

        for (CoolAttribute ca : localVars) {
            if (ca.getInitExpression() != null) {
                CoolExpr init = ca.getInitExpression();
                init.accept(this);
                sb.append(this.stack.pop());
                existingParams.add(ca.getTypeName().getValueString());
            }
        }

        this.currentFunction.setParamTab(existingParams.stream().toList());

        CoolExpr body = cl.getExpression();
        body.accept(this);
        sb.append(this.stack.pop());

        this.stack.push(sb.toString());
    }

    @Override
    public void visitCoolMethod(CoolMethod cm) {
        ArrayList<CoolFormal> params = cm.getParameters().getParameters();
        List<String> fixedParamList = params
                .stream()
                .map(CoolFormal::getNameString)
                .toList();
        MipsFunctionObj func = new MipsFunctionObj(this.currentClass + "." + cm.getNameString(), fixedParamList);
        this.currentFunction = func;

        func.addCommand("addiu $sp $sp -12\n");
        func.addCommand("sw $fp 12($sp)\n");
        func.addCommand("sw $s0 8($sp)\n");
        func.addCommand("sw $ra 4($sp)\n");
        func.addCommand("addiu $fp $sp 4\n");
        func.addCommand("move $s0 $a0\n");

        if (cm.getBody() != null && !cm.getBody().isEmpty()) {
            // the expression (may have) to be responsible for moving $s0 back into $a0
            for (CoolExpr expr : cm.getBody()) {
                expr.accept(this);
                func.addCommand(this.stack.pop());
            }
        } else {
            // TODO: At what points during execution is it important that self is moved back into $a0?
            func.addCommand("move $a0 $s0\n");
        }

//        func.addCommand("move $a0 $s0\n");
        func.addCommand("lw $fp 12($sp)\n");
        func.addCommand("lw $s0 8($sp)\n");
        func.addCommand("lw $s0 4($sp)\n");

        // TODO: gotta take into account the arguments pushed onto the stack, runtime expects the callee to pop them off
        // - offset is calculated using $fp as an anchor
        // - $fp is at $ra i.e. 4($sp) so adding 12 will get you the first argument passed to the function
        // this step has to be done at the end because expressions in the body (such as let) can change the
        int argumentByteSize = fixedParamList.size() * 4;
        int totalBytesPop = 12 + argumentByteSize;
        String stackUp = String.format("addiu $sp $sp %s\n", totalBytesPop);
        func.addCommand(stackUp);
        func.addCommand("jr $ra\n");

        this.symbolTable.putSymbol(func.getLabel(), func);
    }

    @Override
    public void visitCoolMethodDispatch(CoolMethodDispatch cmd) {
        // the general steps for method dispatch are as follows:
        // 1. push the appropriate arguments onto the stack, incrementing stack pointer as appropriate
        // 1. determine which class we need to look at (class resolution)
        // 1. find the method (load class' dispatch table, load pointer to method into $t1
        // 1. `jalr $t1`
        // increment stack pointer
        StringBuilder sb = new StringBuilder();

        CoolIdentifier ci = cmd.getIdentifier();
        String methodName = ci.getValueString();
        String labelName = this.generateNewLabel();

        ArrayList<CoolExpr> arguments = cmd.getArguments();
        Collections.reverse(arguments);

        // push arguments onto stack
        for (CoolExpr ce : arguments) {
            ce.accept(this);
            sb.append(this.stack.pop());
            sb.append("sw $a0 0($sp)\n");
            sb.append("addiu $sp $sp -4\n");
        }

        // target class is "self" for this variant of method dispatch:
        sb.append("# self method dispatch: ").append(methodName).append("\n");
        sb.append("move $a0 $s0\n");

        // check for void and abort
        sb.append("# if $a0 is somehow $zero (i.e. void) then we abort instead");
        sb.append("bne $a0 $zero ").append(labelName);
        sb.append("la $a0 filename\n");
        sb.append("li $t1 1\n");
        sb.append("jal _dispatch_abort\n");

        // load dispatch table for class, always the 3rd item in the layout
        sb.append(labelName).append(":\n");
        sb.append("lw $t1 8($a0)\n");

        // determine the offset of the method, then multiply by 4
        String fqMethodName = String.format("%s.%s", this.currentClass.getLabel(), methodName);
        int offset = this.currentClass.findMethodPos(fqMethodName) * 4;
        // load pointer to method
        sb.append("lw $t1 ").append(offset).append("($t1)").append("\n");
        // finally jump
        sb.append("jalr $t1\n");

        this.stack.push(sb.toString());
    }

    @Override
    public void visitCoolParamList(CoolParamList cpl) {

    }

    @Override
    public void visitCoolParenthesisExpr(CoolParenthesisExpr cpe) {
        CoolExpr ce = cpe.getExpression();
        ce.accept(this);
    }

    @Override
    public void visitCoolProgram(CoolProgram cp) {
        CoolClass root = cp.getRoot();
        root.accept(this);
    }

    @Override
    public void visitCoolUnaryOp(CoolUnaryOp cuo) {
        StringBuilder sb = new StringBuilder();

        CoolUnaryOp.OPERATOR op = cuo.getOp();
        switch(op) {
            case CoolUnaryOp.OPERATOR.COMPLEMENT -> {
                CoolExpr expr = cuo.getExpression();
                expr.accept(this);
                sb.append(this.stack.pop());
                sb.append("lw $t1 12($a0)\n");
                sb.append("neg $t1 $t1\n");
                // result remains in $a0 according to spec.
                sb.append("sw $t1 12($a0)\n");
            }
            case CoolUnaryOp.OPERATOR.NOT -> {
                String label = this.generateNewLabel();
                CoolExpr expr = cuo.getExpression();
                sb.append(this.stack.pop());

                sb.append("lw $t1 12($a0)\n");
                sb.append("la $a0 bool_const1\n");
                sb.append("beqz $t1 ").append(label).append("\n");
                sb.append("la $a0 bool_const0\n");
                // everything under the label is filled out by other expressions
                sb.append(label).append(":\n");
            }
        }

        this.stack.push(sb.toString());
    }

    @Override
    public void visitCoolWhile(CoolWhile cw) {

    }

    @Override
    public void visitCoolString(CoolString cs) {
        StringBuilder sb = new StringBuilder();
        String contents = cs.getValue();
        String label = "str_const" + this.constCounter;
        MipsIntConst strSize = new MipsIntConst(label + "_size", this.tagTable.get("Int"), contents.length());

        // create MipsStrConst
        MipsStrConst strConst = new MipsStrConst(label, this.tagTable.get("String"), strSize, contents);

        // add it to the Symbol Table
        this.symbolTable.putSymbol(label, strConst);

        // create instruction to add its label to $a0
        sb.append("# string literal: ").append(cs).append("\n");
        sb.append("la $a0 ").append(label).append("\n");

        // push that instruction onto the stack so the rest of the visitor can access it.
        this.stack.push(sb.toString());

        // increment counter for the next const
        this.constCounter += 1;
    }

    @Override
    public void visitCoolBool(CoolBool cb) {
        StringBuilder sb = new StringBuilder();
        boolean value = cb.getValue();
        String inst = "";

        // This may be incorrect - I'm not sure.
        sb.append("# Bool constant: ").append(cb);
        if (value) {
            sb.append("la $a0 bool_const1\n");
        } else {
            sb.append("la $a0 bool_const0\n");
        }

        this.stack.push(inst);
    }

    @Override
    public void visitCoolInteger(CoolInteger ci) {
        StringBuilder sb = new StringBuilder();
        int contents = ci.getValue();
        String label = "int_const" + this.constCounter;
        MipsIntConst intConst = new MipsIntConst(label, this.tagTable.get("Int"), contents);

        this.symbolTable.putSymbol(label, intConst);
        sb.append("# integer literal:").append(ci);
        sb.append("la $a0 ").append(label).append("\n");

        this.constCounter += 1;
        this.stack.push(sb.toString());
    }

    @Override
    public void visitCoolSelf(CoolSelf cs) {
    }

    @Override
    public void visitCoolIdentifier(CoolIdentifier ci) {
        StringBuilder sb = new StringBuilder();

        // local scope (i.e. within a let, can be brought up to function scope during code gen)
        // first look in function params
        // finally in current class
        int inFunction = this.currentFunction.findParamPos(ci.getValueString());
        int inClass = this.currentClass.findAttribPos(ci.getValueString());

        // if (somehow) the identifier is in both function and class, favor the function because it shadows
        if (inFunction > 0 && inClass > 0) {
            sb.append("la $a0 ").append((inFunction + 3) * 4).append("($s0)\n");
        } else if (inFunction > 0) {
            sb.append("la $a0 ").append((inFunction + 3) * 4).append("($s0)\n");
        } else if (inClass > 0) {
            sb.append("la $a0 ").append((inClass + 3) * 4).append("($s0)\n");
        }

        this.stack.push(sb.toString());
    }
}
