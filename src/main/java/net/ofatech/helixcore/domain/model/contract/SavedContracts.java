package net.ofatech.helixcore.domain.model.contract;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Everything about contracts that is kept between server runs.
 *
 * @param contracts every contract, in the order they were offered
 */
public record SavedContracts(List<Contract> contracts) {

    public static final SavedContracts EMPTY = new SavedContracts(List.of());

    public SavedContracts {
        contracts = List.copyOf(contracts);
    }

    public Optional<Contract> find(String id) {
        return contracts.stream().filter(contract -> contract.id().equals(id)).findFirst();
    }

    /** The same with that contract added, or in the place of its earlier version. */
    public SavedContracts with(Contract contract) {
        List<Contract> next = new ArrayList<>(contracts);
        next.replaceAll(one -> one.id().equals(contract.id()) ? contract : one);
        if (find(contract.id()).isEmpty()) {
            next.add(contract);
        }
        return new SavedContracts(next);
    }
}
