package dev.breezy.reckon;

public record Finding(CheckType check, double observed, double threshold, String detail) {
}
