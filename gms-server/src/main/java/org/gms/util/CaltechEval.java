package org.gms.util;

import java.util.*;

public class CaltechEval
{
    final String expression;
    String[] Operators;
    int[] OperatorsArgs;
    boolean[] OperatorsLeftRight;
    int[] OperatorsPrecedence;
    int NOPERATORS;
    
    public CaltechEval(final String s) {
        this.init();
        // 部分技能 common 字段中保留了源数据行尾，如 5321003 的 damage 和 prop。
        this.expression = s.replace(" ", "").replace("\t", "").replace("\r", "").replace("\n", "");
    }
    
    public static void main(final String[] args) {
        if (args == null || args.length != 1) {
            System.exit(0);
        }
        final CaltechEval m = new CaltechEval(args[0]);
        System.out.println(args[0].replace(" ", "") + " = " + m.evaluate());
    }
    
    private void init() {
        this.NOPERATORS = 21;
        this.Operators = new String[this.NOPERATORS];
        this.OperatorsArgs = new int[this.NOPERATORS];
        this.OperatorsLeftRight = new boolean[this.NOPERATORS];
        this.OperatorsPrecedence = new int[this.NOPERATORS];
        this.Operators[0] = "+";
        this.OperatorsArgs[0] = 2;
        this.OperatorsLeftRight[0] = true;
        this.OperatorsPrecedence[0] = 2;
        this.Operators[1] = "-";
        this.OperatorsArgs[1] = 2;
        this.OperatorsLeftRight[1] = true;
        this.OperatorsPrecedence[1] = 2;
        this.Operators[2] = "*";
        this.OperatorsArgs[2] = 2;
        this.OperatorsLeftRight[2] = true;
        this.OperatorsPrecedence[2] = 3;
        this.Operators[3] = "/";
        this.OperatorsArgs[3] = 2;
        this.OperatorsLeftRight[3] = true;
        this.OperatorsPrecedence[3] = 3;
        this.Operators[4] = "sin";
        this.OperatorsArgs[4] = 1;
        this.OperatorsLeftRight[4] = false;
        this.OperatorsPrecedence[4] = 10;
        this.Operators[5] = "cos";
        this.OperatorsArgs[5] = 1;
        this.OperatorsLeftRight[5] = false;
        this.OperatorsPrecedence[5] = 10;
        this.Operators[6] = "tan";
        this.OperatorsArgs[6] = 1;
        this.OperatorsLeftRight[6] = false;
        this.OperatorsPrecedence[6] = 10;
        this.Operators[7] = "exp";
        this.OperatorsArgs[7] = 1;
        this.OperatorsLeftRight[7] = false;
        this.OperatorsPrecedence[7] = 10;
        this.Operators[8] = "sqrt";
        this.OperatorsArgs[8] = 1;
        this.OperatorsLeftRight[8] = false;
        this.OperatorsPrecedence[8] = 10;
        this.Operators[9] = "asin";
        this.OperatorsArgs[9] = 1;
        this.OperatorsLeftRight[9] = false;
        this.OperatorsPrecedence[9] = 10;
        this.Operators[10] = "acos";
        this.OperatorsArgs[10] = 1;
        this.OperatorsLeftRight[10] = false;
        this.OperatorsPrecedence[10] = 10;
        this.Operators[11] = "atan";
        this.OperatorsArgs[11] = 1;
        this.OperatorsLeftRight[11] = false;
        this.OperatorsPrecedence[11] = 10;
        this.Operators[12] = "atan2";
        this.OperatorsArgs[12] = 2;
        this.OperatorsLeftRight[12] = false;
        this.OperatorsPrecedence[12] = 10;
        this.Operators[13] = "max";
        this.OperatorsArgs[13] = 2;
        this.OperatorsLeftRight[13] = false;
        this.OperatorsPrecedence[13] = 10;
        this.Operators[14] = "min";
        this.OperatorsArgs[14] = 2;
        this.OperatorsLeftRight[14] = false;
        this.OperatorsPrecedence[14] = 10;
        this.Operators[15] = ",";
        this.OperatorsArgs[15] = 2;
        this.OperatorsLeftRight[15] = true;
        this.OperatorsPrecedence[15] = 1;
        this.Operators[16] = "u";
        this.OperatorsArgs[16] = 1;
        this.OperatorsLeftRight[16] = false;
        this.OperatorsPrecedence[16] = 4;
        this.Operators[17] = "d";
        this.OperatorsArgs[17] = 1;
        this.OperatorsLeftRight[17] = false;
        this.OperatorsPrecedence[17] = 4;
        this.Operators[18] = "n";
        this.OperatorsArgs[18] = 1;
        this.OperatorsLeftRight[18] = false;
        this.OperatorsPrecedence[18] = 11;
        this.Operators[19] = "log";
        this.OperatorsArgs[19] = 2;
        this.OperatorsLeftRight[19] = false;
        this.OperatorsPrecedence[19] = 11;
        this.Operators[20] = "%";
        this.OperatorsArgs[20] = 2;
        this.OperatorsLeftRight[20] = true;
        this.OperatorsPrecedence[20] = 10;
    }
    
    public double evaluate() {
        return this.eval(this.expression);
    }
    
    private int getOperator(final String op) {
        for (int i = 0; i < this.NOPERATORS; ++i) {
            if (op.equals(this.Operators[i]) && op.length() == this.Operators[i].length()) {
                return i;
            }
        }
        return -1;
    }
    
    private double doOp(final String op, final double arg1, final double arg2) {
        switch (op) {
            case "+": {
                return arg1 + arg2;
            }
            case "-": {
                return arg1 - arg2;
            }
            case "*": {
                return arg1 * arg2;
            }
            case "/": {
                return arg1 / arg2;
            }
            case "sin": {
                return Math.sin(arg1);
            }
            case "cos": {
                return Math.cos(arg1);
            }
            case "tan": {
                return Math.tan(arg1);
            }
            case "exp": {
                return Math.exp(arg1);
            }
            case "sqrt": {
                return Math.sqrt(arg1);
            }
            case "asin": {
                return Math.asin(arg1);
            }
            case "acos": {
                return Math.acos(arg1);
            }
            case "atan": {
                return Math.atan(arg1);
            }
            case "atan2": {
                return Math.atan2(arg1, arg2);
            }
            case "max": {
                return Math.max(arg1, arg2);
            }
            case "min": {
                return Math.min(arg1, arg2);
            }
            case "u": {
                return Math.ceil(arg1);
            }
            case "d": {
                return Math.floor(arg1);
            }
            case "n": {
                return -arg1;
            }
            case "log": {
                return Math.log(arg2) / Math.log(arg1);
            }
            case "%": {
                return arg1 % arg2;
            }
            default: {
                throw new RuntimeException("Invalid operator: " + op);
            }
        }
    }
    
    private boolean inOperand(final char c) {
        return (c >= '0' && c <= '9') || c == '.';
    }
    
    private Vector<String> toTokens(final String s) {
        final Vector<String> tokenStrings = new Vector<String>(1);
        StringBuilder operand = new StringBuilder();
        StringBuilder operator = new StringBuilder();
        int nd = 0;
        int nt = 0;
        int i = 0;
        while (i < s.length()) {
            final char c = s.charAt(i);
            char cnext = ' ';
            if (i < s.length() - 1) {
                cnext = s.charAt(i + 1);
            }
            if (nt > 0 && operator.toString().equals("atan") && c == '2') {
                tokenStrings.addElement("atan2");
                operator = new StringBuilder();
                nt = 0;
                ++i;
            }
            else if (this.inOperand(c)) {
                operand.append(s.charAt(i));
                ++nd;
                if (nt > 0) {
                    tokenStrings.addElement(operator.toString());
                }
                nt = 0;
                operator = new StringBuilder();
                ++i;
            }
            else if (c == 'e' && nd > 0 && i < s.length() - 2 && (cnext == '+' || cnext == '-' || this.inOperand(cnext))) {
                operand.append(c);
                operand.append(cnext);
                nd += 2;
                nt = 0;
                i += 2;
            }
            else if (c == '(' || c == ')') {
                if (nd > 0) {
                    tokenStrings.addElement(operand.toString());
                }
                nd = 0;
                operand = new StringBuilder();
                if (nt > 0) {
                    tokenStrings.addElement(operator.toString());
                }
                operator = new StringBuilder("" + c);
                tokenStrings.addElement(operator.toString());
                nt = 0;
                operator = new StringBuilder();
                ++i;
            }
            else {
                if (nd > 0) {
                    tokenStrings.addElement(operand.toString());
                }
                nd = 0;
                operand = new StringBuilder();
                operator.append(c);
                if (operator.toString().equals("+") || operator.toString().equals("-") || operator.toString().equals("*") || operator.toString().equals("/") || operator.toString().equals(",")) {
                    tokenStrings.addElement(operator.toString());
                    nt = 0;
                    operator = new StringBuilder();
                }
                else {
                    ++nt;
                }
                ++i;
            }
        }
        if (nd > 0) {
            tokenStrings.addElement(operand.toString());
            nt = 0;
        }
        if (nt > 0) {
            tokenStrings.addElement(operator.toString());
        }
        return tokenStrings;
    }
    
    private double eval(final String s) {
        // reduceTokens 已经反复处理全部有效算符。剩余未知 token 时再调用不会有任何进展。
        Vector<String> tokens = reduceTokens(toTokens(s));
        if (tokens.size() != 1) throw new NumberFormatException();
        return Double.parseDouble(tokens.elementAt(0));
    }
    
    public Vector<String> reduceTokens(final Vector<String> tokens) {
        double leftValue = 0.0;
        while (tokens.indexOf("(") != -1) {
            final int ib = tokens.indexOf("(");
            Vector<String> bracketTokens = new Vector<String>();
            int brackets = 1;
            for (int it = ib + 1; it < tokens.size(); ++it) {
                final String st = tokens.elementAt(it);
                if (st.equals(")")) {
                    --brackets;
                }
                else if (st.equals("(")) {
                    ++brackets;
                }
                if (brackets == 0) {
                    for (int i3 = ib + 1; i3 < it; ++i3) {
                        bracketTokens.addElement(tokens.elementAt(i3));
                    }
                    final int startsize = bracketTokens.size();
                    bracketTokens = this.reduceTokens(bracketTokens);
                    final int endsize = bracketTokens.size();
                    int ip = ib;
                    for (int i4 = 0; i4 < bracketTokens.size(); ++i4) {
                        tokens.setElementAt(bracketTokens.elementAt(i4), ip++);
                    }
                    for (int j = 0; j < startsize - endsize + 2; ++j) {
                        tokens.removeElementAt(ip);
                    }
                    break;
                }
            }
            if (brackets != 0) throw new NumberFormatException();
        }
        while (tokens.size() > 1) {
            int maxprec = 0;
            int ipos = -1;
            for (int it2 = 0; it2 < tokens.size(); ++it2) {
                final String st2 = tokens.elementAt(it2);
                final int iop = this.getOperator(st2);
                if (iop != -1) {
                    if (this.OperatorsPrecedence[iop] >= maxprec) {
                        maxprec = this.OperatorsPrecedence[iop];
                        ipos = it2;
                    }
                }
            }
            if (ipos == -1) {
                return tokens;
            }
            int it2 = ipos;
            final String st2 = tokens.elementAt(it2);
            final int iop = this.getOperator(st2);
            if (this.OperatorsLeftRight[iop]) {
                if (!st2.equals(",")) {
                    int ipt = it2 - 1;
                    if (it2 > 0) {
                        final String stleft = tokens.elementAt(it2 - 1);
                        if (this.getOperator(stleft) != -1) {
                            ipt = it2;
                            leftValue = 0.0;
                        }
                        else {
                            leftValue = Double.parseDouble(stleft);
                        }
                    }
                    else {
                        ipt = 0;
                        leftValue = 0.0;
                    }
                    String stright = tokens.elementAt(it2 + 1);
                    final double rightValue1 = Double.parseDouble(stright);
                    final double value = this.doOp(st2, leftValue, rightValue1);
                    stright = "" + value;
                    tokens.setElementAt(stright, ipt);
                    tokens.removeElementAt(ipt + 1);
                    if (it2 <= 0 || ipt == it2) {
                        continue;
                    }
                    tokens.removeElementAt(ipt + 1);
                }
                else {
                    tokens.removeElementAt(it2);
                }
            }
            else {
                final int nargs = this.OperatorsArgs[iop];
                String stright = tokens.elementAt(it2 + 1);
                final double rightValue1 = Double.parseDouble(stright);
                double rightValue2 = 0.0;
                if (nargs > 1) {
                    stright = tokens.elementAt(it2 + 2);
                    rightValue2 = Double.parseDouble(stright);
                }
                final double value = this.doOp(st2, rightValue1, rightValue2);
                stright = "" + value;
                tokens.setElementAt(stright, it2);
                tokens.removeElementAt(it2 + 1);
                if (nargs <= 1) {
                    continue;
                }
                tokens.removeElementAt(it2 + 1);
            }
        }
        return tokens;
    }
}
