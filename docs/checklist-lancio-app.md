# Checklist prima di lanciare un'app o un sito

Fonte: video di antonio_bartolucci sui rischi delle app create con Lovable, Cursor o Supabase, analizzato il 04/12/2026.
Si usa quando si sviluppa o si pubblica qualcosa (app, sito, landing, automazione cloud).
[V] = fonte aperta e controllata; [S] = stima o dato da riverificare.

## I cinque controlli

1. **Tetto di spesa reale sul cloud.**
   - Scegliere un hosting con un limite che blocca il servizio, oppure un piano a prezzo fisso.
   - Mettere una CDN o un firewall (WAF) davanti al sito.
   - Caso: Netlify, febbraio 2024. Sito statico gratuito, circa 190 TB di traffico in 4 giorni per un attacco DoS, conto di 104.500 $, poi azzerato dopo il clamore pubblico [V].
2. **RLS attiva su ogni tabella Supabase.**
   - La chiave pubblica (anon key) nel JavaScript è normale; le regole RLS sono obbligatorie.
   - Caso: CVE-2025-48757, gravità 9.3. Su 1.645 app Lovable, 170 (10,3%) avevano il database esposto [V].
   - Esposizione di dati personali = data breach: notifica al Garante entro 72 ore se c'è rischio per le persone (art. 33 GDPR); sanzione fino a 10 milioni o al 2% del fatturato (art. 83, par. 4) [S, da riverificare sul testo].
3. **Consenso esplicito e documentato prima di SMS o email promozionali** (art. 130 D.Lgs. 196/2003, verificato il 29/11/2026).
   - Caso: Università e-Campus, Garante 18/07/2023, 75.000 €. Gli SMS erano andati avanti per 6 anni anche dopo le opposizioni, e l'ateneo non rispondeva al Garante [V].
   - L'"interesse legittimo" non basta.
4. **Accessibilità: testo alternativo sulle immagini e navigazione completa da tastiera.**
   - EAA recepito con il D.Lgs. 82/2022, operativo dal 28/06/2025, controllato da AgID [V].
   - Sono esclusi i servizi delle microimprese (meno di 10 dipendenti E fatturato fino a 2 milioni): basta superare UNA delle due soglie per essere obbligati [V, fonte secondaria].
   - Riguarda servizi precisi (commercio elettronico verso i consumatori, banche, trasporti, e-book), non ogni landing [S].
   - Sanzioni da 5.000 a 40.000 € [S: da verificare sul testo vigente su Normattiva].
5. **Limiti alle funzioni cloud: numero massimo di istanze, timeout, niente cicli tra funzioni.**
   - I budget alert di Google Cloud mandano solo un'email, non fermano la spesa [S].
   - Caso: Milkie Way 2020, circa 72.000 $ per un ciclo tra Cloud Run e Firebase, poi condonati [S: non verificato].

## Avvertenze

- Il video esagera: le bollette enormi sono state spesso condonate e le multe hanno colpito comportamenti gravi o ripetuti.
- Il rischio concreto per un progetto piccolo è una bolletta di qualche migliaio di euro o dati esposti.
- Un assistente AI sistema la parte tecnica; la parte legale (l'EAA si applica? il consenso è valido?) va verificata.
- Prima di applicarlo a un caso reale, verificare con un professionista abilitato.
