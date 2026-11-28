const area = document.querySelector("#area");
const electricity = document.querySelector("#electricity");
const summary = document.querySelector("#summary");
const grid = document.querySelector("#stands");
const dateFormat = new Intl.DateTimeFormat("fr-TN", {dateStyle: "long", timeZone: "UTC"});
const formatDate = value => dateFormat.format(new Date(value));

async function readJson(url) {
    const response = await fetch(url);
    if (!response.ok) throw new Error("Réponse indisponible");
    return response.json();
}

function renderStands(stands) {
    const filtering = Number(area.value) > 0 || electricity.checked;
    let matches = 0;
    const cards = stands.map(stand => {
        const match = stand.area >= Number(area.value) && (!electricity.checked || stand.electricity);
        if (match) matches += 1;
        const card = document.createElement("article");
        card.className = filtering && match ? "stand match" : "stand";
        const code = document.createElement("strong");
        code.textContent = stand.code;
        const details = document.createElement("small");
        const supply = stand.electricity ? "Avec prise" : "Sans prise";
        details.textContent = `${stand.area} m² · ${supply}${filtering && match ? " · Compatible" : ""}`;
        card.append(code, details);
        return card;
    });
    grid.replaceChildren(...cards);
    summary.textContent = filtering ? `${matches} sur ${stands.length} stands correspondent aux critères.` : `${stands.length} stands sur le plan.`;
}

readJson("/api/market").then(market => {
    document.querySelector("#status").textContent = market.open ? "Candidatures ouvertes" : "Candidatures closes";
    document.querySelector("#dates").textContent = `${formatDate(market.startsOn)} – ${formatDate(market.endsOn)}`;
    document.querySelector("#deadline").textContent = formatDate(market.deadline);
}).catch(() => {
    document.querySelector("#status").textContent = "Calendrier indisponible";
});

readJson("/api/stands").then(stands => {
    renderStands(stands);
    area.addEventListener("change", () => renderStands(stands));
    electricity.addEventListener("change", () => renderStands(stands));
}).catch(() => {
    summary.textContent = "Le plan est indisponible. Rechargez la page pour réessayer.";
    area.disabled = true;
    electricity.disabled = true;
});
