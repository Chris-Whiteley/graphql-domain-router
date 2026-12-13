package io.github.chriswhiteley.graphqlrouter.execution;
import graphql.language.*;
import graphql.parser.Parser;
import java.util.*;
/** Selects an operation and gathers root fields through fragments/aliases, without a home-grown parser. */
public record GraphQlOperation(OperationDefinition.Operation type, Set<String> rootFields) {
    public GraphQlOperation { rootFields = Set.copyOf(rootFields); }
    public static GraphQlOperation parse(GraphQlRequest request) {
        var document = new Parser().parseDocument(request.document());
        var operations = document.getDefinitionsOfType(OperationDefinition.class);
        OperationDefinition selected;
        if (request.operationName() == null) {
            if (operations.size() != 1) throw new IllegalArgumentException("operationName is required when a document has multiple operations");
            selected = operations.getFirst();
        } else {
            var matches = operations.stream().filter(op -> request.operationName().equals(op.getName())).toList();
            if (matches.size() != 1) throw new IllegalArgumentException("operationName must identify exactly one operation");
            selected = matches.getFirst();
        }
        var fragments = new HashMap<String, FragmentDefinition>();
        for (var fragment : document.getDefinitionsOfType(FragmentDefinition.class)) {
            if (fragments.put(fragment.getName(), fragment) != null)
                throw new IllegalArgumentException("Duplicate fragment name");
        }
        var fields = new LinkedHashSet<String>();
        collect(selected.getSelectionSet(), fragments, new HashSet<>(), fields);
        return new GraphQlOperation(selected.getOperation(), fields);
    }
    private static void collect(SelectionSet selections, Map<String, FragmentDefinition> fragments,
                                Set<String> visiting, Set<String> fields) {
        for (var selection : selections.getSelections()) {
            if (selection instanceof Field field) fields.add(field.getName());
            else if (selection instanceof InlineFragment inline) collect(inline.getSelectionSet(), fragments, visiting, fields);
            else if (selection instanceof FragmentSpread spread) {
                var fragment = fragments.get(spread.getName());
                if (fragment == null || !visiting.add(spread.getName()))
                    throw new IllegalArgumentException("Missing or cyclic root fragment");
                collect(fragment.getSelectionSet(), fragments, visiting, fields);
                visiting.remove(spread.getName());
            }
        }
    }
}
