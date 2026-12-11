package com.example.ui.tutorial

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.QuestionAnswer
import androidx.compose.material.icons.outlined.Shield

internal object TutorialContentCatalogFrDe {

    fun buildFrenchSections(): List<TutorialSectionModel> = listOf(
        // A. Getting Started (French)
        TutorialSectionModel(
            id = "getting_started",
            icon = Icons.Default.Home,
            title = "Premiers pas",
            shortDescription = "Découvrez l'écran d'accueil, le menu principal et l'organisation de votre armoire à pharmacie.",
            introduction = "Armoire à Pharmacie vous aide à organiser les médicaments du foyer, suivre les dates de péremption, programmer des rappels de doses quotidiens, gérer les renouvellements et scanner les boîtes de médicaments hors ligne.",
            visualWorkflowSteps = listOf(
                "Accueil",
                "Cartes d'état",
                "Menu principal",
                "Actions rapides"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Explorer l'écran d'accueil",
                    description = "Le haut de l'écran d'accueil affiche trois cartes récapitulatives : Total des médicaments, Expire bientôt et Expirés. Appuyez sur une carte pour filtrer la liste correspondante."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Bannières de renouvellement et usage unique",
                    description = "Sous les cartes de résumé, des bannières dédiées permettent d'ouvrir les médicaments à renouveler (stock épuisé) et les médicaments à usage unique."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Utiliser le menu principal",
                    description = "Appuyez sur le bouton Menu en haut à droite pour accéder à Ajouter un médicament, Scanner la boîte, Horaires des médicaments, Catégories, Exporter et imprimer, Paramètres, Tutoriel, Signaler un problème et aux fonctionnalités Pro."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Consulter les alertes et paramètres",
                    description = "Appuyez sur l'icône de cloche pour voir les alertes d'expiration ou ouvrez les Paramètres pour personnaliser le thème, la langue et la période d'alerte."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Conseil de démarrage",
                    descriptionOrBody = "Commencez par ajouter 2 ou 3 médicaments courants, puis réglez votre période d'alerte avant expiration dans les Paramètres."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Outil d'organisation",
                    descriptionOrBody = "Cette application organise vos données saisies et ne remplace jamais l'avis médical d'un médecin ou d'un pharmacien."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_dashboard",
                    destination = TutorialActionDestination.HOME_DASHBOARD,
                    label = "Ouvrir l'accueil",
                    icon = Icons.Default.Home
                ),
                TutorialActionShortcut(
                    id = "shortcut_open_settings_intro",
                    destination = TutorialActionDestination.SETTINGS,
                    label = "Ouvrir les paramètres",
                    icon = Icons.Default.Settings
                )
            ),
            relatedSectionIds = listOf("managing_medicines", "scanning_identification", "settings_personalization"),
            searchKeywords = listOf("accueil", "démarrer", "menu", "tableau de bord", "premiers pas")
        ),

        // B. Managing Medicines (French)
        TutorialSectionModel(
            id = "managing_medicines",
            icon = Icons.Default.Medication,
            title = "Gestion des médicaments",
            shortDescription = "Ajoutez, consultez, modifiez et supprimez des médicaments avec le suivi des quantités et du stockage.",
            introduction = "Chaque fiche médicament regroupe les informations d'identification (nom commercial, principe actif, dosage, forme) et l'état du stock (quantité restante, unité, date de péremption et lieu de conservation).",
            visualWorkflowSteps = listOf(
                "Ajouter / Scanner",
                "Saisir les détails",
                "Choisir le type",
                "Enregistrer"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Ouvrir l'écran d'ajout",
                    description = "Appuyez sur le bouton + de l'accueil ou choisissez « Ajouter un médicament » dans le menu principal."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Remplir les champs obligatoires et optionnels",
                    description = "Le nom commercial, la quantité initiale (> 0) et une date de péremption future sont requis. Le principe actif, le dosage, la forme, le lieu de stockage et les indications sont optionnels."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Choisir la classification de renouvellement",
                    description = "Sélectionnez « Médicament renouvelable (Régulier) » pour les traitements continus ou « Médicament à usage unique » pour les traitements temporaires."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Consulter, modifier ou supprimer",
                    description = "Appuyez sur un médicament pour ouvrir ses détails, enregistrer une prise, modifier ses informations, programmer un rappel ou le supprimer."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Réfrigération automatique",
                    descriptionOrBody = "Activer « Nécessite une réfrigération » remplit automatiquement le lieu de stockage sur Réfrigérateur."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Validation de la date d'expiration",
                    descriptionOrBody = "Lors de l'ajout d'un nouveau médicament, une date d'expiration future est exigée pour éviter d'ajouter par erreur une boîte déjà périmée."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_add_medicine",
                    destination = TutorialActionDestination.ADD_MEDICINE,
                    label = "Ajouter un médicament",
                    icon = Icons.Default.AddCircleOutline
                ),
                TutorialActionShortcut(
                    id = "shortcut_view_all_medicines",
                    destination = TutorialActionDestination.MEDICINE_LIST_ALL,
                    label = "Voir tous les médicaments",
                    icon = Icons.Default.Medication
                )
            ),
            relatedSectionIds = listOf("scanning_identification", "expiry_tracking", "refill_management"),
            searchKeywords = listOf("ajouter", "modifier", "supprimer", "nom commercial", "quantité", "stockage", "réfrigérateur")
        ),

        // C. Medicine Expiry Tracking (French)
        TutorialSectionModel(
            id = "expiry_tracking",
            icon = Icons.Default.AccessTime,
            title = "Suivi des dates de péremption",
            shortDescription = "Comprenez les badges de validité et configurez votre période d'alerte avant expiration.",
            introduction = "L'application vérifie en permanence les dates de péremption enregistrées afin de vous avertir à l'avance et de bloquer automatiquement les médicaments périmés dans les horaires de prise.",
            visualWorkflowSteps = listOf(
                "Valide (Vert)",
                "Expire bientôt (Orange)",
                "Expiré (Rouge)",
                "Blocage sécurité"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Comprendre les trois états",
                    description = "• Valide (Vert) : le médicament est en cours de validité.\n• Expire bientôt (Orange) : la date de péremption approche selon votre seuil d'alerte.\n• Expiré (Rouge) : la date de péremption est atteinte ou dépassée."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Filtrer les médicaments proches de l'expiration",
                    description = "Appuyez sur la carte « Expire bientôt » ou « Expirés » sur l'écran d'accueil pour afficher uniquement les boîtes concernées."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Personnaliser la période d'alerte",
                    description = "Dans les Paramètres, choisissez un préréglage (3, 7, 14 ou 30 jours) ou saisissez une durée personnalisée entre 1 et 365 jours."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Consulter le centre d'alertes",
                    description = "Appuyez sur l'icône de cloche sur l'écran d'accueil pour parcourir les alertes de péremption."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Prévoir un délai suffisant",
                    descriptionOrBody = "Réglez la période d'alerte sur 14 ou 30 jours pour vos traitements chroniques afin d'avoir le temps de les renouveler."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Protection contre les médicaments périmés",
                    descriptionOrBody = "Les médicaments expirés ne peuvent pas être programmés ni marqués comme pris. Éliminez-les en les rapportant à votre pharmacie."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_expiring_list",
                    destination = TutorialActionDestination.MEDICINE_LIST_EXPIRING,
                    label = "Voir Expire bientôt",
                    icon = Icons.Default.AccessTime
                ),
                TutorialActionShortcut(
                    id = "shortcut_notifications_screen",
                    destination = TutorialActionDestination.NOTIFICATIONS,
                    label = "Ouvrir les alertes",
                    icon = Icons.Default.NotificationsActive
                )
            ),
            relatedSectionIds = listOf("settings_personalization", "schedules_reminders"),
            searchKeywords = listOf("péremption", "expiration", "expiré", "alerte", "jours", "valide")
        ),

        // D. Medicine Schedules and Reminders (French)
        TutorialSectionModel(
            id = "schedules_reminders",
            icon = Icons.Default.EventRepeat,
            title = "Horaires et rappels de prises",
            shortDescription = "Créez des routines de prise, recevez des rappels et suivez votre historique quotidien.",
            introduction = "Le planificateur vous permet de définir des horaires précis pour vos médicaments valides et en stock, de suivre vos prises sur une chronologie quotidienne ou un calendrier, et de déduire automatiquement les doses prises.",
            visualWorkflowSteps = listOf(
                "Choisir médicament",
                "Fréquence et heures",
                "Recevoir rappel",
                "Pris / Ignoré / Reporté"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Créer un horaire de prise",
                    description = "Ouvrez « Horaires des médicaments » et appuyez sur +. Sélectionnez un médicament valide et disponible en stock."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Définir la fréquence et les créneaux horaires",
                    description = "Choisissez Quotidien, Jours spécifiques ou Intervalle de jours, puis ajoutez les heures de prise et la quantité par dose."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Enregistrer Pris, Ignoré ou Reporté",
                    description = "Dans l'onglet Chronologie, marquez chaque dose comme Prise, Ignorée ou Reportée. L'état « Pris » déduit automatiquement la dose du stock restant."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Modifier, mettre en pause ou arrêter",
                    description = "Dans l'onglet Horaires, vous pouvez modifier un horaire, le mettre en pause temporairement, le reprendre ou l'arrêter."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Vérification de suffisance du stock",
                    descriptionOrBody = "Lors de la création d'un horaire, l'application calcule si votre stock couvre toute la période prévue."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Avertissement médical",
                    descriptionOrBody = "Les horaires sont basés sur les données que vous saisissez. Suivez toujours l'ordonnance de votre médecin ou pharmacien."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_schedules",
                    destination = TutorialActionDestination.MEDICATION_SCHEDULES,
                    label = "Ouvrir les horaires",
                    icon = Icons.Default.EventRepeat
                )
            ),
            relatedSectionIds = listOf("expiry_tracking", "refill_management"),
            searchKeywords = listOf("horaire", "rappel", "dose", "pris", "ignoré", "reporté", "calendrier")
        ),

        // E. Refill Management (French)
        TutorialSectionModel(
            id = "refill_management",
            icon = Icons.Default.Autorenew,
            title = "Gestion des renouvellements",
            shortDescription = "Suivez les médicaments renouvelables épuisés et séparez-les des traitements à usage unique.",
            introduction = "L'application distingue les médicaments réguliers à renouveler des traitements ponctuels afin que vous sachiez exactement quels médicaments racheter lorsque la quantité atteint zéro.",
            visualWorkflowSteps = listOf(
                "Classer le médicament",
                "Stock à 0",
                "Liste Renouvellement",
                "Mettre à jour la quantité"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Renouvelable vs Usage unique",
                    description = "Les médicaments renouvelables sont vos traitements continus ; les médicaments à usage unique correspondent aux cures temporaires."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Que se passe-t-il quand le stock atteint 0 ?",
                    description = "Lorsqu'un médicament renouvelable atteint 0, il apparaît automatiquement dans l'écran « Renouvellement requis »."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Réapprovisionner un médicament",
                    description = "Ouvrez la fiche du médicament depuis « Renouvellement requis », appuyez sur Modifier et saisissez la nouvelle quantité et la nouvelle date de péremption."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Modifier la classification à tout moment",
                    descriptionOrBody = "Vous pouvez basculer un médicament entre Renouvelable et Usage unique depuis son écran de détails."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Prises bloquées à stock zéro",
                    descriptionOrBody = "Les doses ne peuvent pas être marquées comme prises tant que la quantité restante est égale à 0."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_refill_needed",
                    destination = TutorialActionDestination.REFILL_NEEDED,
                    label = "Ouvrir Renouvellement requis",
                    icon = Icons.Default.Autorenew
                ),
                TutorialActionShortcut(
                    id = "shortcut_one_time_meds",
                    destination = TutorialActionDestination.ONE_TIME_MEDICATIONS,
                    label = "Ouvrir Usage unique",
                    icon = Icons.Default.Medication
                )
            ),
            relatedSectionIds = listOf("managing_medicines", "schedules_reminders"),
            searchKeywords = listOf("renouvellement", "stock", "épuisé", "usage unique", "zéro")
        ),

        // F. Medicine Scanning and Identification (French)
        TutorialSectionModel(
            id = "scanning_identification",
            icon = Icons.Default.DocumentScanner,
            title = "Scan et identification des boîtes",
            shortDescription = "Photographiez jusqu'à 6 faces d'une boîte pour extraire automatiquement le texte et les dates.",
            introduction = "Le scanner multi-faces utilise la reconnaissance optique hors ligne pour lire le nom commercial, le principe actif, le dosage, la forme, le numéro de lot et la date de péremption sur l'emballage.",
            visualWorkflowSteps = listOf(
                "Capturer les faces",
                "Extraction OCR",
                "Vérifier les candidats",
                "Confirmer la péremption"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Capturer les faces de la boîte",
                    description = "Ouvrez « Scanner la boîte » et photographiez la face avant, la face arrière et le rabat portant la date EXP."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Analyser et comparer les valeurs",
                    description = "Appuyez sur « Analyser et vérifier » pour inspecter les valeurs extraites et choisir parmi les candidats suggérés."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Confirmer la date de péremption",
                    description = "Vérifiez et cochez la confirmation de la date de péremption et de la réfrigération avant de passer au formulaire d'ajout."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Éclairage uniforme",
                    descriptionOrBody = "Évitez les reflets sur les boîtes brillantes et maintenez l'emballage bien à plat pour une lecture optimale."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Vérification humaine obligatoire",
                    descriptionOrBody = "Les dates gravées sans encre peuvent être difficiles à lire par caméra. Vérifiez toujours la date sur la boîte réelle."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_scan_box",
                    destination = TutorialActionDestination.SCAN_BOX,
                    label = "Ouvrir le scanner de boîte",
                    icon = Icons.Default.DocumentScanner
                )
            ),
            relatedSectionIds = listOf("managing_medicines", "expiry_tracking"),
            searchKeywords = listOf("scanner", "caméra", "boîte", "ocr", "reconnaissance")
        ),

        // G. Search and Organization (French)
        TutorialSectionModel(
            id = "search_organization",
            icon = Icons.Default.Search,
            title = "Recherche, catégories et exportation",
            shortDescription = "Recherchez instantanément vos médicaments, organisez-les par catégorie et exportez en CSV ou PDF.",
            introduction = "Retrouvez rapidement n'importe quel médicament grâce à la barre de recherche instantanée, aux filtres d'état, aux catégories thérapeutiques et aux outils d'exportation.",
            visualWorkflowSteps = listOf(
                "Recherche instantanée",
                "Filtres d'état",
                "Catégories",
                "Export CSV / PDF"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Rechercher depuis l'accueil",
                    description = "Saisissez le nom commercial ou le principe actif dans la barre de recherche de l'écran d'accueil."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Organiser par catégories",
                    description = "Ouvrez « Catégories » dans le menu pour parcourir ou créer des groupes thérapeutiques."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Exporter en CSV ou PDF",
                    description = "Ouvrez « Exporter et imprimer » pour générer un fichier CSV ou un rapport PDF/texte partageable."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Emporter sa liste en consultation",
                    descriptionOrBody = "Exportez votre inventaire avant un rendez-vous médical pour partager facilement vos traitements en cours."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Vérifier les filtres actifs",
                    descriptionOrBody = "Si un médicament ne s'affiche pas, effacez le texte de recherche ou consultez l'écran « Renouvellement requis »."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_categories",
                    destination = TutorialActionDestination.CATEGORIES,
                    label = "Ouvrir les catégories",
                    icon = Icons.Default.Category
                ),
                TutorialActionShortcut(
                    id = "shortcut_export_print",
                    destination = TutorialActionDestination.PRINT_EXPORT,
                    label = "Exporter et imprimer",
                    icon = Icons.Default.PictureAsPdf
                )
            ),
            relatedSectionIds = listOf("getting_started", "privacy_data_management"),
            searchKeywords = listOf("recherche", "catégories", "exporter", "imprimer", "csv", "pdf")
        ),

        // H. Settings and Personalization (French)
        TutorialSectionModel(
            id = "settings_personalization",
            icon = Icons.Default.Settings,
            title = "Paramètres et personnalisation",
            shortDescription = "Changez le thème, la langue de l'application et la période d'alerte avant expiration.",
            introduction = "L'écran Paramètres regroupe toutes vos préférences d'affichage, de langue et de délais d'alerte, sauvegardées immédiatement sur votre appareil.",
            visualWorkflowSteps = listOf(
                "Ouvrir Paramètres",
                "Période d'alerte",
                "Mode de thème",
                "Langue"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Changer le mode de thème",
                    description = "Dans les Paramètres, choisissez entre Système, Mode clair ou Mode sombre."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Changer la langue de l'application",
                    description = "Basculez à tout moment entre l'arabe (RTL), l'anglais, le français et l'allemand."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Régler la période d'alerte avant expiration",
                    description = "Sélectionnez 3, 7, 14 ou 30 jours, ou saisissez une valeur personnalisée de 1 à 365 jours."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Application immédiate",
                    descriptionOrBody = "Les changements de langue et de thème s'appliquent instantanément sans redémarrer l'application."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Contrôle du thème centralisé",
                    descriptionOrBody = "Pour garder l'accueil épuré, le changement de thème se fait exclusivement dans les Paramètres."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_settings_main",
                    destination = TutorialActionDestination.SETTINGS,
                    label = "Ouvrir les paramètres",
                    icon = Icons.Default.Settings
                )
            ),
            relatedSectionIds = listOf("expiry_tracking", "getting_started"),
            searchKeywords = listOf("paramètres", "thème", "sombre", "clair", "langue", "français", "arabe")
        ),

        // I. Premium Features (French)
        TutorialSectionModel(
            id = "premium_features",
            icon = Icons.Default.WorkspacePremium,
            title = "Fonctionnalités Premium (Pro)",
            shortDescription = "Découvrez les outils inclus dans l'abonnement Pro et ce qui reste 100 % gratuit.",
            introduction = "Toutes les fonctionnalités hors ligne (inventaire, scanner OCR, suivi de péremption, rappels, renouvellements et export CSV/PDF) sont gratuites. Un seul abonnement Pro débloque les trois services connectés.",
            visualWorkflowSteps = listOf(
                "Outils hors ligne gratuits",
                "Plan Pro unique",
                "Recherche IA & Vocale",
                "Chat en direct"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Ce qui est inclus dans Pro",
                    description = "• Recherche IA en ligne\n• Assistant et recherche vocale IA\n• Centre d'aide en ligne et chat en direct avec notre équipe"
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "S'abonner ou restaurer ses achats",
                    description = "Ouvrez « Abonnement Premium » pour choisir une formule mensuelle ou annuelle, ou appuyez sur « Restaurer les achats »."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Gestion et annulation",
                    description = "En cas d'annulation, votre accès Pro reste actif jusqu'à la fin de la période de facturation en cours."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Restaurer après réinstallation",
                    descriptionOrBody = "Utilisez le bouton « Restaurer les achats » pour récupérer votre abonnement actif sans payer à nouveau."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Connexion Internet requise pour Pro",
                    descriptionOrBody = "La recherche IA, la recherche vocale IA et le chat en direct nécessitent une connexion Internet active."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_premium_screen",
                    destination = TutorialActionDestination.PREMIUM_SUBSCRIPTION,
                    label = "Voir l'abonnement Premium",
                    icon = Icons.Default.WorkspacePremium
                ),
                TutorialActionShortcut(
                    id = "shortcut_ai_search",
                    destination = TutorialActionDestination.AI_SEARCH,
                    label = "Ouvrir la recherche IA",
                    icon = Icons.Default.Search
                )
            ),
            relatedSectionIds = listOf("help_customer_support", "privacy_data_management"),
            searchKeywords = listOf("premium", "pro", "abonnement", "recherche ia", "vocale", "restaurer")
        ),

        // J. Help Center and Customer Support (French)
        TutorialSectionModel(
            id = "help_customer_support",
            icon = Icons.Default.SupportAgent,
            title = "Centre d'aide, chat en direct et signalement de bug",
            shortDescription = "Contactez le support humain en direct ou envoyez un rapport de problème technique avec captures d'écran.",
            introduction = "L'application propose deux canaux distincts : le Centre d'aide et chat en direct pour l'assistance utilisateur (Pro), et l'écran « Signaler un problème » (accessible à tous) pour envoyer des rapports techniques.",
            visualWorkflowSteps = listOf(
                "Choisir le canal",
                "Chat support (Pro)",
                "Signaler un problème",
                "Captures & Diagnostics"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Utiliser le chat en direct (Pro)",
                    description = "Ouvrez « Centre d'aide et chat en direct » pour discuter avec un agent humain et recevoir ses réponses dans l'application."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Signaler un bug ou problème technique",
                    description = "Ouvrez « Signaler un problème » depuis le menu ou les Paramètres, choisissez une catégorie et décrivez le problème."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Joindre des captures et prévisualiser les diagnostics",
                    description = "Ajoutez jusqu'à 3 captures d'écran, prévisualisez les données techniques anonymisées, cochez votre accord et envoyez le rapport."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Conserver l'identifiant du rapport",
                    descriptionOrBody = "Après l'envoi d'un rapport de bug, un numéro unique (Report ID) s'affiche pour votre suivi."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Deux systèmes indépendants",
                    descriptionOrBody = "Les rapports de bugs sont transmis directement à l'équipe technique via un canal dédié, séparé du support client."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_help_center",
                    destination = TutorialActionDestination.HELP_CENTER,
                    label = "Ouvrir le Centre d'aide",
                    icon = Icons.Default.SupportAgent
                ),
                TutorialActionShortcut(
                    id = "shortcut_bug_report",
                    destination = TutorialActionDestination.BUG_REPORT,
                    label = "Signaler un problème",
                    icon = Icons.Outlined.BugReport
                )
            ),
            relatedSectionIds = listOf("privacy_data_management", "troubleshooting_faq"),
            searchKeywords = listOf("aide", "support", "chat", "bug", "problème", "capture")
        ),

        // K. Privacy and Data Management (French)
        TutorialSectionModel(
            id = "privacy_data_management",
            icon = Icons.Outlined.Shield,
            title = "Confidentialité et gestion des données",
            shortDescription = "Découvrez comment vos données sont stockées localement et comment votre vie privée est protégée.",
            introduction = "Armoire à Pharmacie est conçue selon une architecture locale d'abord : vos médicaments, stocks et horaires sont enregistrés sur votre appareil dans une base de données locale.",
            visualWorkflowSteps = listOf(
                "Base locale",
                "Scan hors ligne",
                "Diagnostics nettoyés",
                "Consentement explicite"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Stockage local hors ligne",
                    description = "Vos fiches de médicaments, dates de péremption et horaires sont conservés localement sur votre téléphone."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Fonctionnalités utilisant Internet",
                    description = "La connexion réseau n'est utilisée que lorsque vous lancez une recherche IA, un chat de support ou un rapport de bug."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Nettoyage automatique des diagnostics",
                    description = "Les journaux techniques joints aux rapports de bugs masquent automatiquement les clés secrètes et vos noms/doses de médicaments."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Sauvegardes régulières",
                    descriptionOrBody = "Exportez régulièrement votre inventaire en CSV depuis « Exporter et imprimer » avant de changer de téléphone."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Suppression définitive",
                    descriptionOrBody = "La suppression d'un médicament efface immédiatement sa fiche et son stock de la base locale."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_privacy_export",
                    destination = TutorialActionDestination.PRINT_EXPORT,
                    label = "Sauvegarder / Exporter",
                    icon = Icons.Default.PictureAsPdf
                )
            ),
            relatedSectionIds = listOf("search_organization", "help_customer_support"),
            searchKeywords = listOf("confidentialité", "données", "hors ligne", "local", "sécurité")
        ),

        // L. Troubleshooting and FAQ (French)
        TutorialSectionModel(
            id = "troubleshooting_faq",
            icon = Icons.Outlined.QuestionAnswer,
            title = "Dépannage et questions fréquentes (FAQ)",
            shortDescription = "Solutions rapides aux questions courantes sur les rappels, les dates de péremption, le scanner et Pro.",
            introduction = "Consultez les réponses ci-dessous pour résoudre rapidement les problèmes les plus fréquents.",
            visualWorkflowSteps = listOf(
                "Identifier le problème",
                "Vérifier la cause",
                "Ouvrir l'écran lié",
                "Résoudre"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Vérifier les permissions et l'état du médicament",
                    description = "La plupart des blocages de rappel proviennent d'une permission de notification désactivée, d'un médicament expiré ou d'un stock à 0."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Consulter les questions fréquentes ci-dessous",
                    description = "Parcourez les réponses détaillées et utilisez les boutons d'action directe."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Besoin d'aide supplémentaire ?",
                    descriptionOrBody = "Si le problème persiste, appuyez sur « Signaler un problème » ci-dessous pour contacter l'équipe technique."
                )
            ),
            importantNotes = emptyList(),
            faqItems = listOf(
                TutorialFaqItem(
                    id = "faq_reminders_not_appearing",
                    question = "Pourquoi je ne reçois pas les rappels de médicaments ?",
                    answer = "1. Ouvrez Horaires des médicaments et accordez l'autorisation de notification Android si demandée.\n2. Vérifiez que l'horaire est Actif (et non En pause).\n3. Vérifiez que le médicament n'est pas expiré.",
                    actionDestination = TutorialActionDestination.MEDICATION_SCHEDULES,
                    actionLabel = "Ouvrir les horaires"
                ),
                TutorialFaqItem(
                    id = "faq_marked_expired",
                    question = "Pourquoi un médicament est-il affiché Expiré ou Expire bientôt ?",
                    answer = "Un médicament est Expiré (Rouge) lorsque sa date de péremption est atteinte ou dépassée, et Expire bientôt (Orange) lorsqu'il entre dans la période d'alerte configurée dans les Paramètres.",
                    actionDestination = TutorialActionDestination.SETTINGS,
                    actionLabel = "Vérifier la période d'alerte"
                ),
                TutorialFaqItem(
                    id = "faq_cannot_create_schedule",
                    question = "Pourquoi je ne peux pas créer d'horaire ou enregistrer une dose ?",
                    answer = "Pour votre sécurité, l'application bloque la planification et la prise de tout médicament expiré ou dont la quantité restante est 0.",
                    actionDestination = TutorialActionDestination.REFILL_NEEDED,
                    actionLabel = "Ouvrir Renouvellement requis"
                ),
                TutorialFaqItem(
                    id = "faq_medicine_missing",
                    question = "Pourquoi un médicament a-t-il disparu de ma liste disponible ?",
                    answer = "Effacez tout texte dans la barre de recherche. Si sa quantité a atteint 0, consultez « Renouvellement requis » ou « Médicaments à usage unique ».",
                    actionDestination = TutorialActionDestination.MEDICINE_LIST_ALL,
                    actionLabel = "Voir tous les médicaments"
                ),
                TutorialFaqItem(
                    id = "faq_scanner_not_recognizing",
                    question = "Pourquoi le scanner n'a-t-il pas reconnu la date ou le nom ?",
                    answer = "Les dates gravées sans encre ou les reflets peuvent réduire la précision OCR. Reprenez la photo sous un bon éclairage ou saisissez la date manuellement.",
                    actionDestination = TutorialActionDestination.SCAN_BOX,
                    actionLabel = "Ouvrir le scanner"
                ),
                TutorialFaqItem(
                    id = "faq_premium_unavailable",
                    question = "Pourquoi la recherche IA ou le chat en direct est-il verrouillé ?",
                    answer = "Ces fonctionnalités connectées nécessitent un abonnement Premium (Pro) actif. Ouvrez l'écran d'abonnement ou restaurez vos achats.",
                    actionDestination = TutorialActionDestination.PREMIUM_SUBSCRIPTION,
                    actionLabel = "Ouvrir les offres Premium"
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_faq_bug_report",
                    destination = TutorialActionDestination.BUG_REPORT,
                    label = "Signaler un problème",
                    icon = Icons.Outlined.BugReport
                )
            ),
            relatedSectionIds = listOf("schedules_reminders", "expiry_tracking", "help_customer_support"),
            searchKeywords = listOf("faq", "dépannage", "problème", "pourquoi", "question")
        )
    )

    fun buildGermanSections(): List<TutorialSectionModel> = listOf(
        // A. Getting Started (German)
        TutorialSectionModel(
            id = "getting_started",
            icon = Icons.Default.Home,
            title = "Erste Schritte",
            shortDescription = "Lernen Sie die Startseite, das Hauptmenü und den Aufbau Ihrer Hausapotheke kennen.",
            introduction = "Hausapotheke hilft Ihnen dabei, Medikamente im Haushalt zu organisieren, Verfallsdaten zu überwachen, tägliche Einnahmeerinnerungen zu planen, Nachfüllungen zu verwalten und Medikamentenschachteln offline zu scannen.",
            visualWorkflowSteps = listOf(
                "Startseite",
                "Statuskarten",
                "Hauptmenü",
                "Schnellaktionen"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Startseite erkunden",
                    description = "Oben auf der Startseite sehen Sie drei Übersichtskarten: Alle Medikamente, Läuft bald ab und Abgelaufen. Tippen Sie auf eine Karte, um die entsprechende Liste zu öffnen."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Nachfüll- und Einmal-Banner prüfen",
                    description = "Direkt unter den Übersichtskarten führen Sie Banner zu „Nachfüllung erforderlich“ (aufgebrauchte Dauermedikamente) und „Einmalige Medikamente“."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Hauptmenü verwenden",
                    description = "Tippen Sie oben rechts auf das Menüsymbol, um Medikament hinzufügen, Schachtel scannen, Einnahmeplan, Kategorien, Exportieren & Drucken, Einstellungen, Anleitung, Problem melden und Pro-Funktionen zu öffnen."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Warnungen und Einstellungen prüfen",
                    description = "Tippen Sie auf das Glockensymbol für Ablaufwarnungen oder öffnen Sie die Einstellungen, um Designmodus, Sprache und Vorwarnzeit anzupassen."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Tipp für den Einstieg",
                    descriptionOrBody = "Erfassen Sie zuerst 2–3 häufig genutzte Medikamente und legen Sie danach Ihre gewünschte Vorwarnzeit vor Ablauf in den Einstellungen fest."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Organisationswerkzeug",
                    descriptionOrBody = "Hausapotheke verwaltet Ihre eigenen Angaben und ersetzt keine ärztliche oder pharmazeutische Beratung."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_dashboard",
                    destination = TutorialActionDestination.HOME_DASHBOARD,
                    label = "Startseite öffnen",
                    icon = Icons.Default.Home
                ),
                TutorialActionShortcut(
                    id = "shortcut_open_settings_intro",
                    destination = TutorialActionDestination.SETTINGS,
                    label = "Einstellungen öffnen",
                    icon = Icons.Default.Settings
                )
            ),
            relatedSectionIds = listOf("managing_medicines", "scanning_identification", "settings_personalization"),
            searchKeywords = listOf("startseite", "erste schritte", "menü", "übersicht")
        ),

        // B. Managing Medicines (German)
        TutorialSectionModel(
            id = "managing_medicines",
            icon = Icons.Default.Medication,
            title = "Medikamente verwalten",
            shortDescription = "Medikamente hinzufügen, anzeigen, bearbeiten und löschen – inklusive Bestands- und Lagerungsverfolgung.",
            introduction = "Jeder Medikamenteneintrag kombiniert Stammdaten (Handelsname, Wirkstoff, Stärke, Darreichungsform) mit Bestandsdaten (Restmenge, Einheit, Verfallsdatum und Lagerort).",
            visualWorkflowSteps = listOf(
                "Hinzufügen / Scannen",
                "Details eingeben",
                "Typ wählen",
                "Speichern"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Medikament hinzufügen öffnen",
                    description = "Tippen Sie auf die Schaltfläche + auf der Startseite oder wählen Sie „Medikament hinzufügen“ im Hauptmenü."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Pflicht- und optionale Felder ausfüllen",
                    description = "Handelsname, Anfangsmenge (> 0) und ein zukünftiges Verfallsdatum sind erforderlich. Wirkstoff, Stärke, Form, Lagerort und Anwendungsgebiete sind optional."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Nachfüll-Klassifizierung wählen",
                    description = "Wählen Sie „Nachfüllbares Medikament (Dauermedikation)“ für regelmäßige Medikamente oder „Einmaliges Medikament“ für kurzzeitige Behandlungen."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Anzeigen, bearbeiten oder löschen",
                    description = "Tippen Sie auf ein Medikament, um die Detailansicht zu öffnen, eine Einnahme zu protokollieren, Daten zu bearbeiten, einen Einnahmeplan zu erstellen oder den Eintrag zu löschen."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Automatischer Lagerort Kühlschrank",
                    descriptionOrBody = "Wenn Sie „Kühlung erforderlich“ aktivieren, wird der Lagerort automatisch auf Kühlschrank gesetzt."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Prüfung des Verfallsdatums",
                    descriptionOrBody = "Beim Neu-Anlegen eines Medikaments ist ein zukünftiges Verfallsdatum erforderlich, damit keine bereits abgelaufenen Packungen erfasst werden."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_add_medicine",
                    destination = TutorialActionDestination.ADD_MEDICINE,
                    label = "Medikament hinzufügen",
                    icon = Icons.Default.AddCircleOutline
                ),
                TutorialActionShortcut(
                    id = "shortcut_view_all_medicines",
                    destination = TutorialActionDestination.MEDICINE_LIST_ALL,
                    label = "Alle Medikamente anzeigen",
                    icon = Icons.Default.Medication
                )
            ),
            relatedSectionIds = listOf("scanning_identification", "expiry_tracking", "refill_management"),
            searchKeywords = listOf("hinzufügen", "bearbeiten", "löschen", "handelsname", "menge", "lagerort", "kühlung")
        ),

        // C. Medicine Expiry Tracking (German)
        TutorialSectionModel(
            id = "expiry_tracking",
            icon = Icons.Default.AccessTime,
            title = "Verfallsdaten überwachen",
            shortDescription = "Statusanzeigen verstehen, ablaufende Medikamente filtern und die Vorwarnzeit anpassen.",
            introduction = "Hausapotheke prüft laufend alle gespeicherten Verfallsdaten, warnt Sie rechtzeitig vor dem Ablauf und sperrt abgelaufene Medikamente automatisch für aktive Einnahmepläne.",
            visualWorkflowSteps = listOf(
                "Gültig (Grün)",
                "Läuft bald ab (Orange)",
                "Abgelaufen (Rot)",
                "Sicherheitssperre"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Die drei Ablaufstatus verstehen",
                    description = "• Gültig (Grün): Das Medikament ist haltbar.\n• Läuft bald ab (Orange): Das Verfallsdatum liegt innerhalb Ihrer eingestellten Vorwarnzeit.\n• Abgelaufen (Rot): Das Verfallsdatum ist erreicht oder überschritten."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Bald ablaufende oder abgelaufene Medikamente filtern",
                    description = "Tippen Sie auf der Startseite auf „Läuft bald ab“ oder „Abgelaufen“, um direkt die betroffenen Medikamente anzuzeigen."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Vorwarnzeit vor Ablauf anpassen",
                    description = "Wählen Sie in den Einstellungen 3, 7, 14 oder 30 Tage oder geben Sie einen eigenen Wert zwischen 1 und 365 Tagen ein."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Warnungen überprüfen",
                    description = "Tippen Sie auf das Glockensymbol auf der Startseite, um alle aktuellen Ablaufhinweise einzusehen."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Vorwarnzeit für Dauermedikamente",
                    descriptionOrBody = "Stellen Sie 14 oder 30 Tage ein, damit genügend Zeit für ein neues Rezept oder den Apothekenbesuch bleibt."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Schutz vor abgelaufenen Medikamenten",
                    descriptionOrBody = "Abgelaufene Medikamente können weder geplant noch als eingenommen markiert werden. Entsorgen Sie diese fachgerecht."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_expiring_list",
                    destination = TutorialActionDestination.MEDICINE_LIST_EXPIRING,
                    label = "Läuft bald ab öffnen",
                    icon = Icons.Default.AccessTime
                ),
                TutorialActionShortcut(
                    id = "shortcut_notifications_screen",
                    destination = TutorialActionDestination.NOTIFICATIONS,
                    label = "Warnungen öffnen",
                    icon = Icons.Default.NotificationsActive
                )
            ),
            relatedSectionIds = listOf("settings_personalization", "schedules_reminders"),
            searchKeywords = listOf("verfallsdatum", "ablauf", "abgelaufen", "warnung", "tage", "gültig")
        ),

        // D. Medicine Schedules and Reminders (German)
        TutorialSectionModel(
            id = "schedules_reminders",
            icon = Icons.Default.EventRepeat,
            title = "Einnahmepläne und Erinnerungen",
            shortDescription = "Erstellen Sie Einnahmezeiten, erhalten Sie Erinnerungen und protokollieren Sie Ihre Dosen.",
            introduction = "Mit dem Einnahmeplan erstellen Sie strukturierte Routinen für gültige, vorrätige Medikamente, verfolgen anstehende Dosen im Tagesverlauf oder Kalender und buchen eingenommene Mengen automatisch vom Bestand ab.",
            visualWorkflowSteps = listOf(
                "Medikament wählen",
                "Häufigkeit & Zeiten",
                "Erinnerung erhalten",
                "Eingenommen / Übersprungen"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Neuen Einnahmeplan anlegen",
                    description = "Öffnen Sie „Einnahmeplan“ und tippen Sie auf +. Wählen Sie ein gültiges Medikament mit verfügbarem Bestand."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Häufigkeit und Uhrzeiten festlegen",
                    description = "Wählen Sie Täglich, Bestimmte Wochentage oder Alle X Tage und fügen Sie die gewünschten Uhrzeiten und Dosismengen hinzu."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Eingenommen, Übersprungen oder Schlummern",
                    description = "Markieren Sie jede Dosis im Tagesverlauf als Eingenommen, Übersprungen oder Schlummern. „Eingenommen“ reduziert automatisch den Restbestand."
                ),
                TutorialStepItem(
                    stepNumber = 4,
                    title = "Plan bearbeiten, pausieren oder beenden",
                    description = "Im Reiter „Pläne“ können Sie jeden Plan jederzeit anpassen, vorübergehend pausieren, fortsetzen oder beenden."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Automatische Bestandsprüfung",
                    descriptionOrBody = "Beim Anlegen eines Plans prüft die App sofort, ob Ihr aktueller Vorrat für den geplanten Zeitraum ausreicht."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Medizinischer Hinweis",
                    descriptionOrBody = "Einnahmepläne basieren auf Ihren eigenen Eingaben. Halten Sie sich stets an die Anweisungen Ihres Arztes oder Apothekers."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_open_schedules",
                    destination = TutorialActionDestination.MEDICATION_SCHEDULES,
                    label = "Einnahmeplan öffnen",
                    icon = Icons.Default.EventRepeat
                )
            ),
            relatedSectionIds = listOf("expiry_tracking", "refill_management"),
            searchKeywords = listOf("einnahmeplan", "erinnerung", "dosis", "eingenommen", "übersprungen", "kalender")
        ),

        // E. Refill Management (German)
        TutorialSectionModel(
            id = "refill_management",
            icon = Icons.Default.Autorenew,
            title = "Nachfüllverwaltung",
            shortDescription = "Behalten Sie aufgebrauchte Dauermedikamente im Blick und trennen Sie sie von Einmalmedikamenten.",
            introduction = "Die App unterscheidet zwischen nachfüllbaren Dauermedikamenten und einmaligen Kurzzeitbehandlungen, damit Sie sofort sehen, welche Medikamente nachgekauft werden müssen.",
            visualWorkflowSteps = listOf(
                "Typ festlegen",
                "Bestand erreicht 0",
                "Nachfüllung erforderlich",
                "Bestand aktualisieren"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Nachfüllbar vs. Einmalig",
                    description = "Nachfüllbare Medikamente sind für die Dauertherapie gedacht; einmalige Medikamente für zeitlich begrenzte Behandlungen."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Was passiert bei Menge 0?",
                    description = "Sinkt der Bestand eines nachfüllbaren Medikaments auf 0, erscheint es automatisch in der Liste „Nachfüllung erforderlich“."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Medikament wieder auffüllen",
                    description = "Öffnen Sie das Medikament aus „Nachfüllung erforderlich“, tippen Sie auf Bearbeiten und tragen Sie die neue Packungsmenge und das neue Verfallsdatum ein."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Klassifizierung jederzeit änderbar",
                    descriptionOrBody = "Sie können die Einstufung eines Medikaments jederzeit in den Medikamentendetails ändern."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Keine Dosisbuchung bei Bestand 0",
                    descriptionOrBody = "Solange die Restmenge 0 beträgt, können keine Dosen als eingenommen protokolliert werden."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_refill_needed",
                    destination = TutorialActionDestination.REFILL_NEEDED,
                    label = "Nachfüllung erforderlich öffnen",
                    icon = Icons.Default.Autorenew
                ),
                TutorialActionShortcut(
                    id = "shortcut_one_time_meds",
                    destination = TutorialActionDestination.ONE_TIME_MEDICATIONS,
                    label = "Einmalige Medikamente öffnen",
                    icon = Icons.Default.Medication
                )
            ),
            relatedSectionIds = listOf("managing_medicines", "schedules_reminders"),
            searchKeywords = listOf("nachfüllung", "vorrat", "leer", "einmalig", "bestand")
        ),

        // F. Medicine Scanning and Identification (German)
        TutorialSectionModel(
            id = "scanning_identification",
            icon = Icons.Default.DocumentScanner,
            title = "Medikamentenschachtel scannen (OCR)",
            shortDescription = "Fotografieren Sie bis zu 6 Seiten einer Schachtel, um Namen, Wirkstoff und Ablaufdatum zu erkennen.",
            introduction = "Der Mehrseiten-Scanner nutzt lokale Texterkennung (OCR), um Handelsnamen, Wirkstoff, Stärke, Darreichungsform, Chargennummer und Verfallsdatum direkt von der Verpackung auszulesen.",
            visualWorkflowSteps = listOf(
                "Seiten fotografieren",
                "OCR-Analyse",
                "Vorschläge prüfen",
                "Ablaufdatum bestätigen"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Packungsseiten aufnehmen",
                    description = "Öffnen Sie „Medikamentenschachtel scannen“ und fotografieren Sie Vorderseite, Rückseite und die Lasche mit dem Verfallsdatum (EXP)."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Erkannte Werte überprüfen",
                    description = "Tippen Sie auf „Analysieren & Überprüfen“, um die erkannten Felder und alternative Vorschläge einzusehen."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Verfallsdatum bestätigen",
                    description = "Prüfen und bestätigen Sie das erkannte Verfallsdatum sowie eventuelle Kühlhinweise, bevor Sie die Daten in das Formular übernehmen."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Gute Beleuchtung nutzen",
                    descriptionOrBody = "Vermeiden Sie Spiegelungen auf glänzenden Faltschachteln, um die Genauigkeit der Texterkennung zu erhöhen."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Manuelle Kontrolle erforderlich",
                    descriptionOrBody = "Ohne Farbe eingeprägte Daten können schwer lesbar sein. Vergleichen Sie das Verfallsdatum immer mit der Originalpackung."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_scan_box",
                    destination = TutorialActionDestination.SCAN_BOX,
                    label = "Schachtel-Scanner öffnen",
                    icon = Icons.Default.DocumentScanner
                )
            ),
            relatedSectionIds = listOf("managing_medicines", "expiry_tracking"),
            searchKeywords = listOf("scanner", "kamera", "schachtel", "ocr", "texterkennung")
        ),

        // G. Search and Organization (German)
        TutorialSectionModel(
            id = "search_organization",
            icon = Icons.Default.Search,
            title = "Suche, Kategorien und Export",
            shortDescription = "Durchsuchen Sie Ihren Bestand sofort, ordnen Sie nach Kategorien und exportieren Sie als CSV oder PDF.",
            introduction = "Finden Sie jedes Medikament sekundenschnell über die Suchleiste, filtern Sie nach Ablaufstatus, verwalten Sie therapeutische Kategorien und exportieren Sie Bestandsberichte.",
            visualWorkflowSteps = listOf(
                "Sofortsuche",
                "Statusfilter",
                "Kategorien",
                "CSV / PDF Export"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Über die Startseite suchen",
                    description = "Geben Sie Handelsnamen oder Wirkstoff in das Suchfeld auf der Startseite ein."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Nach Kategorien ordnen",
                    description = "Öffnen Sie „Kategorien“ im Hauptmenü, um Medikamente nach Anwendungsgebieten zu gruppieren."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Als CSV oder PDF exportieren",
                    description = "Öffnen Sie „Exportieren & Drucken“, um eine CSV-Tabelle oder einen druckbaren Bericht zu erstellen und zu teilen."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Bestandsliste für den Arztbesuch",
                    descriptionOrBody = "Exportieren Sie Ihre Medikamentenliste vor einem Arzttermin, um alle aktuellen Präparate übersichtlich vorzeigen zu können."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Suchfilter zurücksetzen",
                    descriptionOrBody = "Falls ein Medikament nicht sichtbar ist, löschen Sie den Suchtext oder prüfen Sie die Liste „Nachfüllung erforderlich“."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_categories",
                    destination = TutorialActionDestination.CATEGORIES,
                    label = "Kategorien öffnen",
                    icon = Icons.Default.Category
                ),
                TutorialActionShortcut(
                    id = "shortcut_export_print",
                    destination = TutorialActionDestination.PRINT_EXPORT,
                    label = "Exportieren & Drucken",
                    icon = Icons.Default.PictureAsPdf
                )
            ),
            relatedSectionIds = listOf("getting_started", "privacy_data_management"),
            searchKeywords = listOf("suche", "kategorien", "exportieren", "drucken", "csv", "pdf")
        ),

        // H. Settings and Personalization (German)
        TutorialSectionModel(
            id = "settings_personalization",
            icon = Icons.Default.Settings,
            title = "Einstellungen und Personalisierung",
            shortDescription = "Designmodus, App-Sprache und Vorwarnzeit vor Ablauf individuell anpassen.",
            introduction = "In den Einstellungen passen Sie das Erscheinungsbild, die Sprache und Ihre bevorzugte Vorwarnzeit vor Ablauf zentral an.",
            visualWorkflowSteps = listOf(
                "Einstellungen öffnen",
                "Vorwarnzeit",
                "Designmodus",
                "Sprache"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Designmodus wechseln",
                    description = "Wählen Sie in den Einstellungen zwischen Systemstandard, Heller Modus und Dunkler Modus."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "App-Sprache ändern",
                    description = "Wechseln Sie jederzeit zwischen Arabisch (RTL), Englisch, Französisch und Deutsch."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Vorwarnzeit vor Ablauf festlegen",
                    description = "Wählen Sie 3, 7, 14 oder 30 Tage oder geben Sie eine eigene Tagesanzahl zwischen 1 und 365 ein."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Sofortige Übernahme",
                    descriptionOrBody = "Sprach- und Designänderungen werden sofort ohne Neustart der App übernommen."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Designauswahl nur in den Einstellungen",
                    descriptionOrBody = "Damit die Startseite übersichtlich bleibt, befindet sich der Designumschalter ausschließlich in den Einstellungen."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_settings_main",
                    destination = TutorialActionDestination.SETTINGS,
                    label = "Einstellungen öffnen",
                    icon = Icons.Default.Settings
                )
            ),
            relatedSectionIds = listOf("expiry_tracking", "getting_started"),
            searchKeywords = listOf("einstellungen", "design", "dunkel", "hell", "sprache", "deutsch")
        ),

        // I. Premium Features (German)
        TutorialSectionModel(
            id = "premium_features",
            icon = Icons.Default.WorkspacePremium,
            title = "Premium-Funktionen (Pro)",
            shortDescription = "Erfahren Sie, welche Online-Funktionen im Pro-Abo enthalten sind und was dauerhaft kostenlos bleibt.",
            introduction = "Alle Offline-Kernfunktionen (Bestandsverwaltung, Schachtel-Scanner, Ablaufüberwachung, Erinnerungen, Nachfülllisten und CSV/PDF-Export) sind kostenlos. Ein einziges Pro-Abo schaltet alle drei Online-Dienste frei.",
            visualWorkflowSteps = listOf(
                "Kostenlose Kernfunktionen",
                "Einheitliches Pro-Abo",
                "KI-Text- & Sprachsuche",
                "Live-Chat-Support"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Im Pro-Abo enthaltene Funktionen",
                    description = "• KI-gestützte Online-Medikamentensuche\n• KI-Sprachsuche und Sprachassistent\n• Online-Hilfezentrum & persönlicher Live-Chat"
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Abonnieren oder Käufe wiederherstellen",
                    description = "Öffnen Sie „Premium-Abonnement“, wählen Sie das Monats- oder Jahresabo oder tippen Sie auf „Käufe wiederherstellen“."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Kündigung und Laufzeit",
                    description = "Wenn Sie Ihr Abo kündigen, bleibt Ihr Pro-Zugang bis zum Ende des bereits bezahlten Abrechnungszeitraums aktiv."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Nach Neuinstallation wiederherstellen",
                    descriptionOrBody = "Nutzen Sie „Käufe wiederherstellen“, um ein bestehendes Abo auf Ihrem Gerät wieder zu aktivieren."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Internetverbindung für Pro erforderlich",
                    descriptionOrBody = "KI-Suche, KI-Sprachsuche und Live-Chat benötigen eine aktive Internetverbindung."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_premium_screen",
                    destination = TutorialActionDestination.PREMIUM_SUBSCRIPTION,
                    label = "Premium-Abonnement öffnen",
                    icon = Icons.Default.WorkspacePremium
                ),
                TutorialActionShortcut(
                    id = "shortcut_ai_search",
                    destination = TutorialActionDestination.AI_SEARCH,
                    label = "KI-Suche öffnen",
                    icon = Icons.Default.Search
                )
            ),
            relatedSectionIds = listOf("help_customer_support", "privacy_data_management"),
            searchKeywords = listOf("premium", "pro", "abo", "ki-suche", "sprachsuche", "wiederherstellen")
        ),

        // J. Help Center and Customer Support (German)
        TutorialSectionModel(
            id = "help_customer_support",
            icon = Icons.Default.SupportAgent,
            title = "Hilfezentrum, Live-Chat und Problem melden",
            shortDescription = "Chatten Sie mit dem Support-Team oder senden Sie technische Fehlerberichte mit Bildschirmfotos.",
            introduction = "Die App bietet zwei getrennte Wege: das Hilfezentrum mit persönlichem Live-Chat (Pro) für allgemeine Fragen und „Problem melden“ (für alle Nutzer kostenlos) für technische Fehlerberichte.",
            visualWorkflowSteps = listOf(
                "Kanal wählen",
                "Live-Chat (Pro)",
                "Problem melden",
                "Screenshots & Diagnose"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Persönlichen Live-Chat nutzen (Pro)",
                    description = "Öffnen Sie „Hilfezentrum & Live-Chat“, um direkt mit einem Support-Mitarbeiter zu schreiben."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Technischen Fehler melden",
                    description = "Öffnen Sie „Problem melden“ im Menü oder in den Einstellungen, wählen Sie eine Kategorie und beschreiben Sie den Fehler."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Bildschirmfotos anhängen und absenden",
                    description = "Fügen Sie bis zu 3 Bildschirmfotos hinzu, prüfen Sie die anonymisierten Diagnosedaten, bestätigen Sie Ihre Zustimmung und senden Sie den Bericht ab."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Berichts-ID aufbewahren",
                    descriptionOrBody = "Nach dem Absenden erhalten Sie eine eindeutige Berichts-ID (Report ID) zur späteren Referenz."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Getrennte Kanäle",
                    descriptionOrBody = "Technische Fehlerberichte gehen über einen eigenen Kanal direkt an das Entwicklerteam, unabhängig vom Kundensupport."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_help_center",
                    destination = TutorialActionDestination.HELP_CENTER,
                    label = "Hilfezentrum öffnen",
                    icon = Icons.Default.SupportAgent
                ),
                TutorialActionShortcut(
                    id = "shortcut_bug_report",
                    destination = TutorialActionDestination.BUG_REPORT,
                    label = "Problem melden",
                    icon = Icons.Outlined.BugReport
                )
            ),
            relatedSectionIds = listOf("privacy_data_management", "troubleshooting_faq"),
            searchKeywords = listOf("hilfe", "support", "chat", "fehler", "problem melden", "screenshot")
        ),

        // K. Privacy and Data Management (German)
        TutorialSectionModel(
            id = "privacy_data_management",
            icon = Icons.Outlined.Shield,
            title = "Datenschutz und Datenverwaltung",
            shortDescription = "Wie Ihre Medikamentendaten lokal gespeichert und Ihre Privatsphäre geschützt werden.",
            introduction = "Hausapotheke arbeitet nach dem Offline-First-Prinzip: Ihre Medikamente, Bestände und Einnahmepläne werden lokal in einer Datenbank auf Ihrem Gerät gespeichert.",
            visualWorkflowSteps = listOf(
                "Lokale Datenbank",
                "Offline-Scanner",
                "Bereinigte Diagnose",
                "Ausdrückliche Zustimmung"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Lokale Offline-Speicherung",
                    description = "Alle Medikamente, Verfallsdaten und Einnahmepläne bleiben lokal auf Ihrem Smartphone gespeichert."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Wann eine Internetverbindung genutzt wird",
                    description = "Daten werden nur übertragen, wenn Sie aktiv die KI-Suche, den Live-Chat oder einen Fehlerbericht absenden."
                ),
                TutorialStepItem(
                    stepNumber = 3,
                    title = "Automatische Schwärzung sensibler Daten",
                    description = "Diagnoseprotokolle in Fehlerberichten entfernen automatisch geheime Schlüssel sowie persönliche Medikamentennamen und Dosierungen."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Regelmäßiges Backup exportieren",
                    descriptionOrBody = "Exportieren Sie Ihren Bestand vor einem Gerätewechsel über „Exportieren & Drucken“ als CSV-Datei."
                )
            ),
            importantNotes = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.IMPORTANT_NOTE,
                    title = "Endgültiges Löschen",
                    descriptionOrBody = "Das Löschen eines Medikaments entfernt den Eintrag und seinen Bestand sofort aus der lokalen Datenbank."
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_privacy_export",
                    destination = TutorialActionDestination.PRINT_EXPORT,
                    label = "Sichern / Exportieren",
                    icon = Icons.Default.PictureAsPdf
                )
            ),
            relatedSectionIds = listOf("search_organization", "help_customer_support"),
            searchKeywords = listOf("datenschutz", "daten", "offline", "lokal", "sicherheit")
        ),

        // L. Troubleshooting and FAQ (German)
        TutorialSectionModel(
            id = "troubleshooting_faq",
            icon = Icons.Outlined.QuestionAnswer,
            title = "Fehlerbehebung und häufige Fragen (FAQ)",
            shortDescription = "Schnelle Antworten zu Erinnerungen, Verfallsstatus, Schachtel-Scanner und Pro-Zugang.",
            introduction = "Hier finden Sie direkte Lösungen für die häufigsten Fragen im Alltag mit der App.",
            visualWorkflowSteps = listOf(
                "Frage wählen",
                "Ursache prüfen",
                "Direktaktion nutzen",
                "Gelöst"
            ),
            steps = listOf(
                TutorialStepItem(
                    stepNumber = 1,
                    title = "Berechtigungen und Medikamentenstatus prüfen",
                    description = "Ausbleibende Erinnerungen liegen meist an deaktivierten Android-Benachrichtigungen, abgelaufenen Medikamenten oder einem Bestand von 0."
                ),
                TutorialStepItem(
                    stepNumber = 2,
                    title = "Häufige Fragen unten durchsehen",
                    description = "Lesen Sie die Antworten und springen Sie per Knopfdruck direkt zum passenden Bildschirm."
                )
            ),
            tips = listOf(
                TutorialCallout(
                    type = TutorialCalloutType.TIP,
                    title = "Weitere Hilfe benötigt?",
                    descriptionOrBody = "Falls ein Problem weiterhin besteht, tippen Sie unten auf „Problem melden“, um das Entwicklerteam zu informieren."
                )
            ),
            importantNotes = emptyList(),
            faqItems = listOf(
                TutorialFaqItem(
                    id = "faq_reminders_not_appearing",
                    question = "Warum erhalte ich keine Einnahmeerinnerungen?",
                    answer = "1. Öffnen Sie den Einnahmeplan und erteilen Sie die Android-Benachrichtigungsberechtigung.\n2. Prüfen Sie, ob der Plan Aktiv (nicht Pausiert) ist.\n3. Stellen Sie sicher, dass das Medikament nicht abgelaufen ist.",
                    actionDestination = TutorialActionDestination.MEDICATION_SCHEDULES,
                    actionLabel = "Einnahmeplan öffnen"
                ),
                TutorialFaqItem(
                    id = "faq_marked_expired",
                    question = "Warum wird ein Medikament als Abgelaufen oder Läuft bald ab markiert?",
                    answer = "Ein Medikament gilt als Abgelaufen (Rot), sobald das Verfallsdatum erreicht ist, und als Läuft bald ab (Orange), wenn es innerhalb Ihrer Vorwarnzeit in den Einstellungen liegt.",
                    actionDestination = TutorialActionDestination.SETTINGS,
                    actionLabel = "Vorwarnzeit prüfen"
                ),
                TutorialFaqItem(
                    id = "faq_cannot_create_schedule",
                    question = "Warum kann ich keinen Plan erstellen oder keine Dosis als eingenommen markieren?",
                    answer = "Zu Ihrer Sicherheit sperrt die App die Planung und Einnahme für abgelaufene Medikamente sowie für Medikamente mit Restmenge 0.",
                    actionDestination = TutorialActionDestination.REFILL_NEEDED,
                    actionLabel = "Nachfüllung öffnen"
                ),
                TutorialFaqItem(
                    id = "faq_medicine_missing",
                    question = "Warum fehlt ein Medikament in meiner verfügbaren Liste?",
                    answer = "Löschen Sie eventuellen Text im Suchfeld. Wenn die Menge auf 0 gesunken ist, finden Sie das Medikament unter „Nachfüllung erforderlich“ oder „Einmalige Medikamente“.",
                    actionDestination = TutorialActionDestination.MEDICINE_LIST_ALL,
                    actionLabel = "Alle Medikamente anzeigen"
                ),
                TutorialFaqItem(
                    id = "faq_scanner_not_recognizing",
                    question = "Warum hat der Schachtel-Scanner das Verfallsdatum oder den Namen nicht erkannt?",
                    answer = "Farblos geprägte Daten oder Lichtreflexionen können die OCR-Erkennung erschweren. Fotografieren Sie bei gleichmäßigem Licht erneut oder geben Sie das Datum manuell ein.",
                    actionDestination = TutorialActionDestination.SCAN_BOX,
                    actionLabel = "Schachtel-Scanner öffnen"
                ),
                TutorialFaqItem(
                    id = "faq_premium_unavailable",
                    question = "Warum sind KI-Suche, Sprachsuche oder Live-Chat gesperrt?",
                    answer = "Diese Online-Funktionen erfordern ein aktives Premium-(Pro-)Abo. Öffnen Sie den Premium-Bildschirm zum Abonnieren oder tippen Sie auf „Käufe wiederherstellen“.",
                    actionDestination = TutorialActionDestination.PREMIUM_SUBSCRIPTION,
                    actionLabel = "Premium-Abo öffnen"
                )
            ),
            actionShortcuts = listOf(
                TutorialActionShortcut(
                    id = "shortcut_faq_bug_report",
                    destination = TutorialActionDestination.BUG_REPORT,
                    label = "Problem melden",
                    icon = Icons.Outlined.BugReport
                )
            ),
            relatedSectionIds = listOf("schedules_reminders", "expiry_tracking", "help_customer_support"),
            searchKeywords = listOf("faq", "fehlerbehebung", "problem", "warum", "frage")
        )
    )
}
