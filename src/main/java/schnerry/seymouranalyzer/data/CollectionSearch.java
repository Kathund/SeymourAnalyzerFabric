package schnerry.seymouranalyzer.data;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

public final class CollectionSearch {
    private CollectionSearch() {}

    public record Result(List<ArmorPiece> confirmed, List<ArmorPiece> unassigned, List<ArmorPiece> otherProfiles) {}

    public static Result find(Collection<ArmorPiece> pieces, Collection<String> hexes, String activeProfileId) {
        if (activeProfileId == null || activeProfileId.isBlank()) {
            throw new IllegalArgumentException("An active profile is required to search the collection");
        }
        Set<String> targets = hexes.stream().map(hex -> hex.toUpperCase(Locale.ROOT)).collect(Collectors.toSet());
        List<ArmorPiece> confirmed = new ArrayList<>();
        List<ArmorPiece> unassigned = new ArrayList<>();
        List<ArmorPiece> otherProfiles = new ArrayList<>();
        for (ArmorPiece piece : pieces) {
            if (piece.getHexcode() == null || !targets.contains(piece.getHexcode().toUpperCase(Locale.ROOT))) continue;
            if (piece.isProfileUnassigned()) {
                unassigned.add(piece);
            } else if (activeProfileId.equals(piece.getProfileId())) {
                confirmed.add(piece);
            } else {
                otherProfiles.add(piece);
            }
        }
        return new Result(List.copyOf(confirmed), List.copyOf(unassigned), List.copyOf(otherProfiles));
    }
}
