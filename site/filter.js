for (const filter of document.querySelectorAll("[data-filter]")) {
    const input = filter.querySelector("input");
    const status = filter.querySelector("[role=status]");
    const list = filter.nextElementSibling;
    const items = Array.from(list.querySelectorAll("[data-filter-item]"));
    const groups = Array.from(list.querySelectorAll("[data-filter-group]"));
    const entries = items.map((item) => {
        const category = item.closest("[data-filter-group]")?.querySelector(".category").textContent || "";
        return [item, `${category} ${item.textContent}`.toLowerCase()];
    });

    function update() {
        const terms = input.value.toLowerCase().trim().split(/\s+/);
        let visible = 0;
        for (const [item, searchText] of entries) {
            item.hidden = !terms.every((term) => searchText.includes(term));
            if (!item.hidden) visible += 1;
        }
        for (const group of groups) {
            group.hidden = !group.querySelector("[data-filter-item]:not([hidden])");
        }
        status.textContent = visible === 0 ? "No matches" : `${visible} of ${items.length} shown`;
    }

    input.addEventListener("input", update);
    update();
    filter.hidden = false;
}
