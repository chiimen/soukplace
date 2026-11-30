const area = document.querySelector("#area");
const electricity = document.querySelector("#electricity");
const summary = document.querySelector("#summary");
const grid = document.querySelector("#stands");
const status = document.querySelector("#status");
const dates = document.querySelector("#dates");
const deadline = document.querySelector("#deadline");

const dateFormat = new Intl.DateTimeFormat("fr-TN", {
    dateStyle: "long",
    timeZone: "UTC"
});

const formatDate = value => dateFormat.format(new Date(value));

async function readJson(url) {
    const response = await fetch(url);
    if (!response.ok) {
        throw new Error("Réponse indisponible");
    }
    return response.json();
}

function renderStands(stands) {
    const minimumArea = Number(area.value);
    const needsElectricity = electricity.checked;
    const filtering = minimumArea > 0 || needsElectricity;
    let matches = 0;

    const cards = stands.map(stand => {
        const occupied = stand.artisanName != null;
        const matchesFilters = stand.area >= minimumArea
            && (!needsElectricity || stand.electricity);

        if (matchesFilters) {
            matches += 1;
        }

        const card = document.createElement("article");
        card.className = "stand";
        card.classList.toggle("is-occupied", occupied);
        card.classList.toggle("match", filtering && matchesFilters);

        const code = document.createElement("strong");
        code.textContent = stand.code;

        const exhibitor = document.createElement("span");
        exhibitor.className = "stand-exhibitor";
        exhibitor.textContent = occupied ? stand.artisanName : "Stand libre";

        const details = document.createElement("small");
        const supply = stand.electricity ? "Avec prise" : "Sans prise";
        details.textContent = `${stand.area} m² · ${supply}`;
        if (filtering && matchesFilters) {
            details.textContent += " · Correspond aux filtres";
        }

        card.append(code, exhibitor, details);
        return card;
    });

    grid.replaceChildren(...cards);
    summary.textContent = filtering
        ? `${matches} sur ${stands.length} stands correspondent aux critères.`
        : `${stands.length} stands sur le plan.`;
}

readJson("/api/market").then(market => {
    status.textContent = market.open ? "Candidatures ouvertes" : "Candidatures closes";
    dates.textContent = `${formatDate(market.startsOn)} – ${formatDate(market.endsOn)}`;
    deadline.textContent = formatDate(market.deadline);
}).catch(() => {
    status.textContent = "Calendrier indisponible";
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