// Porter Studio reverse-engineering summary script for Ghidra 12.x.
import ghidra.app.decompiler.DecompInterface;
import ghidra.app.script.GhidraScript;
import ghidra.app.decompiler.DecompileResults;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Program;
import ghidra.program.model.listing.FunctionIterator;
import ghidra.program.model.listing.Data;
import ghidra.program.model.listing.DataIterator;
import ghidra.program.model.mem.MemoryBlock;
import ghidra.program.model.symbol.Symbol;
import ghidra.program.model.symbol.SymbolIterator;
import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;

public class PorterReport extends GhidraScript {
    private String esc(String value) {
        if (value == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\') out.append("\\\\");
            else if (c == '"') out.append("\\\"");
            else if (c == '\n') out.append("\\n");
            else if (c == '\r') out.append("\\r");
            else if (c == '\t') out.append("\\t");
            else if (c < 0x20) out.append(String.format("\\u%04x", (int)c));
            else out.append(c);
        }
        return out.toString();
    }

    private String quote(String value) { return "\"" + esc(value) + "\""; }

    @Override
    public void run() throws Exception {
        String[] args = getScriptArgs();
        if (args.length < 1) throw new IllegalArgumentException("Output JSON path argument is required.");
        File output = new File(args[0]);
        output.getParentFile().mkdirs();
        StringBuilder json = new StringBuilder();
        Program program = currentProgram;
        FunctionIterator functions = program.getFunctionManager().getFunctions(true);
        int functionCount = 0;
        while (functions.hasNext()) { functions.next(); functionCount++; }

        DecompInterface decompiler = new DecompInterface();
        decompiler.openProgram(program);
        FunctionIterator functionIter = program.getFunctionManager().getFunctions(true);
        json.append("{\n  \"schema_version\": 1,\n");
        json.append("  \"program\": {");
        json.append("\"name\":").append(quote(program.getName())).append(",");
        json.append("\"format\":").append(quote(program.getExecutableFormat())).append(",");
        json.append("\"language\":").append(quote(program.getLanguageID().toString())).append(",");
        json.append("\"compiler\":").append(quote(program.getCompilerSpec().getCompilerSpecID().toString()));
        json.append("},\n");
        json.append("  \"summary\": {");
        json.append("\"function_count\":").append(functionCount).append(",");
        json.append("\"memory_block_count\":").append(program.getMemory().getBlocks().length);
        json.append("},\n  \"memory_blocks\":[");
        MemoryBlock[] blocks = program.getMemory().getBlocks();
        for (int i = 0; i < blocks.length; i++) {
            MemoryBlock block = blocks[i];
            if (i > 0) json.append(",");
            json.append("{\"name\":").append(quote(block.getName()));
            json.append(",\"start\":").append(quote(block.getStart().toString()));
            json.append(",\"end\":").append(quote(block.getEnd().toString()));
            json.append(",\"size\":").append(block.getSize());
            json.append(",\"read\":").append(block.isRead());
            json.append(",\"write\":").append(block.isWrite());
            json.append(",\"execute\":").append(block.isExecute()).append("}");
        }
        json.append("],\n  \"functions\":[");
        int emitted = 0;
        int decompiled = 0;
        while (functionIter.hasNext()) {
            Function fn = functionIter.next();
            if (emitted >= 250) break;
            if (emitted > 0) json.append(",");
            json.append("{\"name\":").append(quote(fn.getName()));
            json.append(",\"entry\":").append(quote(fn.getEntryPoint().toString()));
            json.append(",\"body_address_count\":").append(fn.getBody().getNumAddresses());
            json.append(",\"signature\":").append(quote(fn.getSignature().toString()));
            if (decompiled < 10) {
                DecompileResults result = decompiler.decompileFunction(fn, 20, monitor);
                String code = result != null && result.decompileCompleted() && result.getDecompiledFunction() != null
                    ? result.getDecompiledFunction().getC() : "";
                if (code.length() > 4000) code = code.substring(0, 4000) + "\\n/* truncated by Porter Studio */";
                json.append(",\"decompiled\":").append(quote(code));
                decompiled++;
            }
            json.append("}");
            emitted++;
        }
        json.append("],\n  \"functions_truncated\":").append(functionCount > emitted).append(",\n");
        json.append("  \"strings\":[");
        DataIterator dataIter = program.getListing().getDefinedData(true);
        int stringCount = 0;
        while (dataIter.hasNext() && stringCount < 250) {
            Data data = dataIter.next();
            String typeName = data.getDataType().getName().toLowerCase();
            Object value = data.getValue();
            if ((typeName.contains("string") || value instanceof String) && value != null) {
                String str = value.toString();
                if (str.length() > 1000) str = str.substring(0, 1000);
                if (stringCount > 0) json.append(",");
                json.append("{\"address\":").append(quote(data.getAddress().toString()));
                json.append(",\"value\":").append(quote(str)).append("}");
                stringCount++;
            }
        }
        json.append("],\n  \"strings_truncated\":").append(stringCount >= 250).append(",\n");
        json.append("  \"symbols\":[");
        SymbolIterator symbols = program.getSymbolTable().getAllSymbols(true);
        int symbolCount = 0;
        while (symbols.hasNext() && symbolCount < 500) {
            Symbol symbol = symbols.next();
            if (symbolCount > 0) json.append(",");
            json.append("{\"name\":").append(quote(symbol.getName()));
            json.append(",\"address\":").append(quote(symbol.getAddress().toString()));
            json.append(",\"type\":").append(quote(symbol.getSymbolType().toString())).append("}");
            symbolCount++;
        }
        json.append("],\n  \"symbols_truncated\":").append(symbolCount >= 500).append("\n}");
        decompiler.dispose();
        try (PrintWriter writer = new PrintWriter(new FileWriter(output))) {
            writer.print(json.toString());
        }
        println("Porter Studio reverse-engineering report written: " + output.getAbsolutePath());
    }
}
