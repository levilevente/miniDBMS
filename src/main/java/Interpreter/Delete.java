package Interpreter;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Delete implements Command {
    private String name;
    private boolean isEqual;
    private String value;
    private String attr;

    public Delete(String name, String attr, boolean isEqual, String value) {
        this.name = name;
        this.attr = attr;
        this.isEqual = isEqual;
        this.value = value;
    }

    /**
     * Returns the command type as a String
     *
     * @return command type
     */
    @Override
    public String getType() {
        return "DELETE";
    }

    /**
     * Returns the provided table name
     *
     * @return table name
     */
    @Override
    public String getName() {
        return name;
    }

    public static Delete check(String expr) {
        // Nev - a tabla amibol torlunk
        expr = expr.replaceAll("^ | $", "");
        Pattern deleteRegex = Pattern.compile("^DELETE\\s+[a-z][a-z0-9_]*\\s*WHERE\\s+[a-z][a-z0-9_]*\\s+(=|!=)\\s+[a-z0-9][a-z0-9_.,\\-]*$", Pattern.CASE_INSENSITIVE);
        Matcher matcher = deleteRegex.matcher(expr);
        if (!matcher.find()) {
            return null;
        }
        String exprAux = expr.replaceAll("\\s+", " ");
        boolean isEq;
        isEq = !exprAux.contains("!");
        String val = exprAux.substring(exprAux.lastIndexOf(" ") + 1);
        // FONTOS: DELETE tabla WHERE attributum (op) valami ez az alak
        return new Delete(exprAux.split(" ")[1], exprAux.split(" ")[3], isEq, val);
    }

    public boolean isEqual() {
        return isEqual;
    }

    public String getValue() {
        return value;
    }

    public String getAttr() {
        return attr;
    }
}
