<#import "layout.ftlh" as layout>
<@layout.email title="Deadline Updated" button="Go to survey">
    <@layout.headline>
        The deadline for the survey <b>${surveyName}</b> has been updated.
    </@layout.headline>
    <@layout.detail>
        <p style="margin: 0;">New deadline: <b>${newDeadline}</b></p>
    </@layout.detail>
</@layout.email>
