<?xml version="1.0" encoding="UTF-8"?>
<!--
  Archi's element type names, by group. Shared by the build stylesheets
  (viewpoints.xsl, default-properties.xsl) through xsl:include.
  Grouping and Junction are left out: Archi always allows them in viewpoints.
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      exclude-result-prefixes="#all">

   <!-- Archi's element groups (Grouping and Junction are always allowed by Archi) -->
   <xsl:variable name="groups" as="map(xs:string, xs:string*)" select="map {
      '$BusinessElements$': ('BusinessActor', 'BusinessRole', 'BusinessCollaboration', 'BusinessInterface',
            'BusinessProcess', 'BusinessFunction', 'BusinessInteraction', 'BusinessEvent', 'BusinessService',
            'BusinessObject', 'Contract', 'Representation', 'Product'),
      '$ApplicationElements$': ('ApplicationComponent', 'ApplicationCollaboration', 'ApplicationInterface',
            'ApplicationFunction', 'ApplicationInteraction', 'ApplicationProcess', 'ApplicationEvent',
            'ApplicationService', 'DataObject'),
      '$TechnologyElements$': ('Node', 'Device', 'SystemSoftware', 'TechnologyCollaboration', 'TechnologyInterface',
            'Path', 'CommunicationNetwork', 'TechnologyFunction', 'TechnologyProcess', 'TechnologyInteraction',
            'TechnologyEvent', 'TechnologyService', 'Artifact'),
      '$PhysicalElements$': ('Equipment', 'Facility', 'DistributionNetwork', 'Material'),
      '$StrategyElements$': ('Resource', 'Capability', 'ValueStream', 'CourseOfAction'),
      '$MotivationElements$': ('Stakeholder', 'Driver', 'Assessment', 'Goal', 'Outcome', 'Principle',
            'Requirement', 'Constraint', 'Meaning', 'Value'),
      '$ImplementationMigrationElements$': ('WorkPackage', 'Deliverable', 'ImplementationEvent', 'Plateau', 'Gap'),
      '$OtherElements$': ('Location')
   }"/>
   <xsl:variable name="allElements" as="xs:string*"
         select="for $g in map:keys($groups) return $groups($g)"/>
</xsl:stylesheet>
