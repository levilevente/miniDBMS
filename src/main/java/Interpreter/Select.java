package Interpreter;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Select implements Command {
    private String table;
    private ArrayList<String> joinedTables;
    private ArrayList<Field> fields;
    private ArrayList<Filter>filters;

    private ArrayList<Field> groupByFields;
    public Select() {
        joinedTables = new ArrayList<>();
        fields = new ArrayList<>();
        filters = new ArrayList<>();
        groupByFields = new ArrayList<>();
    }

    @Override
    public String getType() {
        return "SELECT";
    }

    @Override
    public String getName() {
        return null;
    }

    public static Select check(String expr) {
        // A kovetkezo kettot globalisan kene
        expr = toLowerCaseExceptQuotes(expr);
        expr = expr.replaceAll("\\s+", " ");
        Pattern selectRegex = Pattern.compile("SELECT .* FROM .*( WHERE .*)?(GROUP BY .*)?", Pattern.CASE_INSENSITIVE);
        Pattern fieldsRegex = Pattern.compile("[a-z*][a-z0-9_.()]*( AS [a-z][a-z0-9_]*)?( ?, ?[a-z][a-z0-9_.()]*( AS [a-z][a-z0-9_]*)?)*", Pattern.CASE_INSENSITIVE);
        Pattern fromRegex = Pattern.compile("[a-z][a-z0-9_]*( JOIN [a-z][a-z0-9_]* (AS [a-z][a-z0-9_]*)? ON [a-z][a-z0-9_]* ?= ?[a-z][a-z0-9_]*)*", Pattern.CASE_INSENSITIVE);
        Pattern whereRegex = Pattern.compile("[a-z0-9_.]+ ?(=|!=|<|>|<=|>=) ?[a-z0-9_.']+( AND [a-z][a-z0-9_.]* ?(=|!=|<|>|<=|>=) ?[a-z][a-z0-9_.']*)*", Pattern.CASE_INSENSITIVE);
        Pattern groupByRegex = Pattern.compile("[a-z][a-z0-9_]*(, [a-z][a-z0-9_]*)*", Pattern.CASE_INSENSITIVE);
        Matcher selectMatch = selectRegex.matcher(expr);
        if (!selectMatch.find()) {
            // System.out.println("No match in select regex: '" + expr + "'");
            return null;
        }

        // TODO: tabla alias-t helyettesiteni meg az elejen

        Select select = new Select();

        // Checking select closure
        String fields = expr.substring(expr.indexOf("select") + 6, expr.indexOf("from"));
        Matcher fieldsMatcher = fieldsRegex.matcher(fields);
        if (!fieldsMatcher.find()) {
            // System.out.println("No match in fields regex '" + fields + "'");
            return null;
        }

        // Checking from closure
        String from;
        if (expr.contains("where")) {
            from = expr.substring(expr.indexOf("from") + 4, expr.indexOf("where") - 1);
        } else {
            from = expr.substring(expr.indexOf("from") + 4);
        }
        Matcher fromMatcher = fromRegex.matcher(from);
        if (!fromMatcher.find()) {
            // System.out.println("No match in from regex: '" + from + "'");
            return null;
        }

        String where;
        // Checking where closure
        if (expr.contains("where")) {
            if(expr.contains("group by")){
                where = expr.substring(expr.indexOf("where") + 6, expr.indexOf("group by") - 1);
            } else {
                where = expr.substring(expr.indexOf("where") + 6);
            }
            Matcher whereMatcher = whereRegex.matcher(where);
            if (!whereMatcher.find()) {
                // System.out.println("No match in where regex: '" + where + "'");
                return null;
            }
        } else {
            where = "";
        }

        String groupBy;
        if(expr.contains("group by")){
            groupBy = expr.substring(expr.indexOf("group by") + 9);
        } else {
            groupBy = "";
        }

        String[] asFields = from.split(" as ");
        if(asFields.length != 0){

            for(int i = 1; i < asFields.length; i++){
                String previous = asFields[i - 1].split(" ")[asFields[i - 1].split(" ").length - 1];
                String alias = asFields[i].split(" ")[0];
                String refTable = previous.split(" ")[previous.split(" ").length - 1];
                fields = fields.replaceAll(" " + alias + "\\.", " " + refTable + ".");
                fields = fields.replaceAll("^" + alias + "\\.", " " + refTable + ".");
                from = from.replaceAll(" " + alias + "\\.", " " + refTable + ".");
                from = from.replaceAll("^" + alias + "\\.", " " + refTable + ".");
                from = from.replace(refTable + " as " + alias, refTable);
                where = where.replaceAll(" " + alias + "\\.", refTable + ".");
                where = where.replaceAll("^" + alias + "\\.", refTable + ".");
                groupBy = groupBy.replaceAll(" " + alias + "\\.", refTable + ".");
                groupBy = groupBy.replaceAll("^" + alias + "\\.", refTable + ".");
            }
        }

        // Splitting up fields
        String[] field = fields.split(",");
        for(String f:field){
            Field resolvedField = Field.getField(f);
            select.getFields().add(resolvedField);
        }
//        for(Field f: select.getFields()){
//            System.out.println(f);
//        }

        from = from.replaceAll("^ | $", "");
        select.setTable(from.split(" ")[0]);
        String[] joinStatements = from.split("join ");

        for(int i = 1; i < joinStatements.length; ++i){
            String[] items = joinStatements[i].split(" ");
            select.getJoinedTables().add(items[0] + "#" + items[2] + "#" + items[4]);
            // System.out.println("JOIN: '" + items[0] + "#" + items[2] + "#" + items[4] + "'");
        }

        if(!where.isEmpty()){
            where = where.replaceAll("^ | $", "");
            String[] filterStatements = where.split(" and ");
            for(String filter:filterStatements){
                String[] items = filter.split("<=|>=|!=|<|>|=");
                String left = items[0].replaceAll("^ | $", "");
                String right = items[1].replaceAll("^ | $", "");
                String op = filter.substring(filter.indexOf(left) + left.length(), filter.indexOf(right)).replace(" ", "");
                select.addFilter(left, right, op);
            }
        }

        if(!groupBy.isEmpty()){
            String[] gFields = groupBy.split(",");
            for(String gField: gFields){
                Field f = Field.getField(gField);
                if(!f.getAlias().isEmpty() || !f.getAggregateFun().isEmpty()){
                    return null;
                }
                select.groupByFields.add(f);
            }
        }

        return select;
    }

    public static String toLowerCaseExceptQuotes(String input) {
        StringBuilder result = new StringBuilder();
        boolean insideQuotes = false;
        StringBuilder quotedContent = new StringBuilder();

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '\'') {
                insideQuotes = !insideQuotes;
                if (!insideQuotes) {
                    result.append(quotedContent).append('\'');
                    quotedContent.setLength(0);
                } else {
                    result.append('\'');
                }
            } else {
                if (insideQuotes) {
                    quotedContent.append(c);
                } else {
                    result.append(Character.toLowerCase(c));
                }
            }
        }

        // In case there are unclosed quotes, append the remaining quoted content
        if (!quotedContent.isEmpty()) {
            result.append(quotedContent);
        }

        return result.toString();
    }

    /**
     * A class to keep track of selected fields
     * parentTable is specified only if the attr is referred with "."
     * or if only one table is included in WHERE statement
     */
    public static class Field {
        private final String attrName;
        private String parentTable;
        private final String alias;
        private final String aggregateFun;

        public Field(String attrName, String parentTable, String alias, String aggregateFun) {
            this.attrName = attrName;
            this.parentTable = parentTable;
            this.alias = alias;
            this.aggregateFun = aggregateFun;
        }

        public String getAttrName() {
            return attrName;
        }

        public String getParentTable() {
            return parentTable;
        }

        public String getAlias() {
            return alias;
        }

        public String getAggregateFun() {
            return aggregateFun;
        }

        public void setParentTable(String parentTable) {
            this.parentTable = parentTable;
        }

        public static Field getField(String expr) {
            String name;
            String parent;
            String aggregate;
            String alias;

            expr = expr.replaceAll("^\\s+|\\s+$", "");

            // Checking alias
            if(expr.matches("[a-z][a-z0-9_.*() ]* as [a-z][a-z0-9_]*")){
                alias = expr.split(" as ")[1].replace(" ", "");;
                expr = expr.split(" as ")[0];
            }else {
                alias = "";
            }

            // Checking aggregate function
            if(expr.matches("(sum|avg|count|min|max)\\([a-z*][a-z0-9_.*]*\\)")){
                aggregate = expr.substring(0, expr.indexOf("(")).replace(" ", "");;
                expr = expr.substring(expr.indexOf("(") + 1, expr.indexOf(")"));
            }else {
                aggregate = "";
            }

            // Checking parent table
            if(expr.matches("[a-z][a-z0-9_]*\\.[a-z][a-z0-9_]*")) {
                parent = expr.split("\\.")[0].replace(" ", "");;
                name = expr.split("\\.")[1];
            }else {
                parent = "";
                name = expr.replace(" ", "");
            }

            return new Field(name, parent, alias, aggregate.toUpperCase());
        }

        @Override
        public String toString() {
            return "Name: '" + attrName + "'\n\tParent Table: '" + parentTable + "'\n\tAlias: '" + alias + "'\n\tAggregate Function: '" + aggregateFun + "'";
        }
    }

    public class Filter{
        private String left;
        private String right;
        private String op;

        private final String leftType;

        private final String rightType;

        private String leftTable;

        private String rightTable;

        public Filter(String left, String right, String op) {
            this.op = op;
            this.leftType = resolveType(left);
            this.rightType = resolveType(right);
            if(left.contains(".") && !leftType.equals("STRING")){
                leftTable = left.split("\\.")[0];
                this.left = left.split("\\.")[1];
            }else{
                leftTable = "";
                this.left = left;
            }
            if(right.contains(".") && !rightType.equals("STRING")){
                rightTable = right.split("\\.")[0];
                this.right = right.split("\\.")[1];
            }else{
                rightTable = "";
                this.right = right;
            }
            if(this.leftType.equals("STRING")){
                this.left = left.replace("'", "");
            }
            if(this.rightType.equals("STRING")){
                this.right = right.replace("'", "");
            }
        }

        public boolean compare(String left, String right){
            int output = comparison(left, right);
            return switch (op) {
                case "=" -> output == 0;
                case "!=" -> output != 0;
                case "<" -> output < 0;
                case "<=" -> output <= 0;
                case ">" -> output > 0;
                case ">=" -> output >= 0;
                default -> false;
            };
        }

        public static int comparison(String o1, String o2) {
            String s1 = o1;
            String s2 = o2;
            try {
                if (Integer.parseInt(s1) > Integer.parseInt(s2)) {
                    return 1;
                } else {
                    if ((Integer.parseInt(s1) == Integer.parseInt(s2))){
                        return 0;
                    }
                    return -1;
                }
            } catch (Exception e) {
                try {
                    if (Double.parseDouble(s1) > Double.parseDouble(s2)) {
                        return 1;
                    } else {
                        if (Double.parseDouble(s1) == Double.parseDouble(s2)){
                            return 0;
                        }
                        return -1;
                    }
                } catch (Exception ex) {
                    int minLength = Math.min(s1.length(), s2.length());

                    for (int i = 0; i < minLength; i++) {
                        if (s1.charAt(i) != s2.charAt(i)) {
                            if (s1.charAt(i) > s2.charAt(i)) {
                                return 1;
                            } else {
                                return -1;
                            }
                        }
                    }

                    if (minLength == s2.length() && minLength == s1.length()) {
                        return 0;
                    } else {
                        return -1;
                    }
                }
            }
        }

        public String getLeft() {
            return left;
        }

        public String getRight() {
            return right;
        }

        public String getOp() {
            return op;
        }

        public void setLeft(String left) {
            this.left = left;
        }

        public void setRight(String right) {
            this.right = right;
        }

        public void setOp(String op) {
            this.op = op;
        }

        public String getLeftType() {
            return leftType;
        }

        public String getRightType() {
            return rightType;
        }

        public String getLeftTable() {
            return leftTable;
        }

        public String getRightTable() {
            return rightTable;
        }

        public void setLeftTable(String leftTable) {
            this.leftTable = leftTable;
        }

        public void setRightTable(String rightTable) {
            this.rightTable = rightTable;
        }

        private String resolveType(String attr){
            if(attr.matches("'.*'")){
                return "STRING";
            }
            try{
                int number = Integer.parseInt(attr);
                return "INT";
            } catch (NumberFormatException _){
                ;
            }
            try{
                double number = Double.parseDouble(attr);
                return "DOUBLE";
            } catch (NumberFormatException _){
                ;
            }
            if(attr.equals("true") || attr.equals("false")){
                return  "BIT";
            }
            return "ATTR";
        }
    }

    public String getTable() {
        return table;
    }

    public void setTable(String table) {
        this.table = table;
    }

    public ArrayList<Field> getFields() {
        return fields;
    }

    public void setFields(ArrayList<Field> fields) {
        this.fields = fields;
    }

    public ArrayList<String> getJoinedTables() {
        return joinedTables;
    }

    public ArrayList<Filter> getFilters() {
        return filters;
    }

    public ArrayList<Field> getGroupByFields() {
        return groupByFields;
    }

    public void addFilter(String left, String right, String op){
        filters.add(new Filter(left, right, op));
    }
}
